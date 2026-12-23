package com.lumera.app.data.stream

import android.content.Context
import com.lumera.app.data.model.StreamQuality
import com.lumera.app.data.model.stremio.Stream
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StreamSortingService @Inject constructor(
    @ApplicationContext private val context: Context
) {

    /** What this TV shows and decodes, read once. */
    val playbackCaps: PlaybackCaps get() = DevicePlaybackCaps.get(context)

    fun sortAndFilter(
        streams: List<Stream>,
        enabledQualities: Set<StreamQuality>,
        excludePhrases: List<String>,
        addonSortOrders: Map<String, Int>,
        sortBy: String = "quality",
        maxSizeGb: Int = 0,
        excludedFormats: Set<String> = emptySet(),
        runtimeMinutes: Int? = null,
        isEpisode: Boolean = false,
        anime: Boolean = false
    ): List<Stream> {
        // Neon Tokyo OS: English speech first, then the best quality, for films, series and anime
        val englishFirst = com.lumera.app.os.NeonOs.active
        val lowerPhrases = excludePhrases
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }

        val maxSizeBytes = if (maxSizeGb > 0) maxSizeGb.toLong() * 1_073_741_824L else Long.MAX_VALUE

        val kept = streams
            .map { stream -> stream to StreamParser.parse(stream) }
            .filter { (_, info) -> info.quality in enabledQualities }
            .filter { (stream, _) ->
                if (lowerPhrases.isEmpty()) return@filter true
                val text = StreamParser.combinedText(stream).lowercase()
                lowerPhrases.none { phrase -> text.contains(phrase) }
            }
            .filter { (_, info) ->
                if (maxSizeGb <= 0) return@filter true
                val sizeBytes = info.sizeBytes ?: return@filter true
                sizeBytes <= maxSizeBytes
            }
            .filter { (_, info) ->
                if (excludedFormats.isEmpty()) return@filter true
                excludedFormats.intersect(info.formats).isEmpty()
            }
            .map { (stream, _) -> stream }
        // Smart: picture this TV can show, sound, a sensible size and a quick start, all at once
        if (sortBy == SORT_SMART) {
            return SourceRanker.rank(kept, playbackCaps, runtimeMinutes, isEpisode, addonSortOrders, englishFirst, anime).map { it.stream }
        }
        val byChoice = buildComparator(addonSortOrders, sortBy)
        return if (englishFirst) kept.sortedWith(compareBy<Stream> { SourceRanker.speechTier(it, anime) }.then(byChoice))
        else kept.sortedWith(byChoice)
    }

    private fun buildComparator(
        addonSortOrders: Map<String, Int>,
        sortBy: String
    ): Comparator<Stream> {
        // Sort chain: chosen primary → other → seeds → addon priority
        var comparator = when (sortBy) {
            "size" -> sortComparatorFor("size").then(sortComparatorFor("quality"))
            else -> sortComparatorFor("quality").then(sortComparatorFor("size"))
        }
        comparator = comparator.then(sortComparatorFor("seeds"))
        comparator = comparator.thenBy { addonSortOrders[it.addonTransportUrl] ?: Int.MAX_VALUE }
        return comparator
    }

    private fun sortComparatorFor(sort: String): Comparator<Stream> {
        return when (sort) {
            "quality" -> compareByDescending { StreamParser.parse(it).quality.sortOrder }
            "size" -> compareByDescending { StreamParser.parse(it).sizeBytes ?: 0L }
            "seeds" -> compareByDescending { StreamParser.parse(it).seeds ?: 0 }
            else -> compareByDescending { StreamParser.parse(it).quality.sortOrder }
        }
    }

    companion object {
        const val SORT_SMART = "smart"

        fun parseEnabledQualities(qualitiesString: String): Set<StreamQuality> {
            if (qualitiesString.isBlank()) return StreamQuality.entries.toSet()
            return qualitiesString.split(",")
                .mapNotNull { StreamQuality.fromKey(it.trim()) }
                .toSet()
        }

        fun parseExcludePhrases(phrasesString: String): List<String> {
            if (phrasesString.isBlank()) return emptyList()
            return phrasesString.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        }

        fun parseExcludedFormats(formatsString: String): Set<String> {
            if (formatsString.isBlank()) return emptySet()
            return formatsString.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        }
    }
}
