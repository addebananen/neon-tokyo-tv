package com.lumera.app.ui.components

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.lumera.app.data.model.stremio.MetaItem

/** How a list of films is ordered. POPULAR keeps the order the catalog gave. */
enum class BrowseSort(val label: String) {
    POPULAR("Popular"),
    NEWEST("Newest"),
    RATING("Top rated"),
    AZ("A–Z"),
    SHORTEST("Shortest");

    fun next(): BrowseSort = entries[(ordinal + 1) % entries.size]
}

/** A decade filter: everything, or one decade ("1990s"), or older than 1980. */
enum class BrowseDecade(val label: String, val from: Int, val to: Int) {
    ANY("Any year", Int.MIN_VALUE, Int.MAX_VALUE),
    D2020("2020s", 2020, 2029),
    D2010("2010s", 2010, 2019),
    D2000("2000s", 2000, 2009),
    D1990("1990s", 1990, 1999),
    D1980("1980s", 1980, 1989),
    OLDER("Classics", Int.MIN_VALUE, 1979);

    fun next(): BrowseDecade = entries[(ordinal + 1) % entries.size]
    fun matches(year: Int?): Boolean = this == ANY || (year != null && year in from..to)
}

/** Lowest rating to show: 0 means any. */
val BrowseMinRatings = listOf(0f, 6f, 7f, 8f)
fun minRatingLabel(min: Float): String = if (min <= 0f) "Any rating" else "★ ${min.toInt()}+"

/** The first four-digit year in "2019", "2019–2023" or "2019-05-01". */
fun MetaItem.yearOrNull(): Int? = releaseInfo?.let { YEAR.find(it)?.value?.toIntOrNull() }
fun MetaItem.ratingOrNull(): Float? = imdbRating?.replace(',', '.')?.toFloatOrNull()?.takeIf { it > 0f }

/** Minutes from "118 min", "1h 58m", "2h" or a bare number; null when unknown. */
fun MetaItem.runtimeMinutes(): Int? {
    val text = runtime?.lowercase() ?: return null
    val h = HOURS.find(text)?.groupValues?.get(1)?.toIntOrNull()
    val m = MINUTES.find(text)?.groupValues?.get(1)?.toIntOrNull()
    if (h != null || m != null) return (h ?: 0) * 60 + (m ?: 0)
    return text.trim().toIntOrNull()
}

private val YEAR = Regex("""(19|20)\d{2}""")
private val HOURS = Regex("""(\d+)\s*h""")
private val MINUTES = Regex("""(\d+)\s*m""")

/**
 * Ordered for [sort]; unknown values sink to the end, ties keep catalog order. Each title's
 * year, rating or length is read once, not on every comparison, so a few hundred posters
 * reorder in a blink on the TV.
 */
fun List<MetaItem>.sortedFor(sort: BrowseSort): List<MetaItem> = when (sort) {
    BrowseSort.POPULAR -> this
    BrowseSort.NEWEST -> keyed { -(it.yearOrNull() ?: Int.MIN_VALUE + 1).toLong() }
    BrowseSort.RATING -> keyed { -(((it.ratingOrNull() ?: -1f) * 100f).toLong()) }
    BrowseSort.AZ -> map { it to it.name.removePrefix("The ").lowercase() }.sortedBy { it.second }.map { it.first }
    BrowseSort.SHORTEST -> keyed { (it.runtimeMinutes() ?: Int.MAX_VALUE).toLong() }
}

/** Stable sort on a key worked out once per item. */
private inline fun List<MetaItem>.keyed(key: (MetaItem) -> Long): List<MetaItem> {
    val keys = LongArray(size) { key(this[it]) }
    return indices.sortedWith { a, b -> keys[a].compareTo(keys[b]) }.map { this[it] }
}

fun List<MetaItem>.filteredFor(
    decade: BrowseDecade = BrowseDecade.ANY,
    minRating: Float = 0f,
    genre: String? = null,
    hideIds: Set<String> = emptySet()
): List<MetaItem> {
    if (decade == BrowseDecade.ANY && minRating <= 0f && genre == null && hideIds.isEmpty()) return this
    return filter { item ->
        item.id !in hideIds &&
            decade.matches(item.yearOrNull()) &&
            (minRating <= 0f || (item.ratingOrNull() ?: 0f) >= minRating) &&
            (genre == null || item.genres?.any { it.equals(genre, ignoreCase = true) } == true)
    }
}

/**
 * Per-profile browse choices: hide watched follows the profile everywhere (rows, grids,
 * search), the sort is remembered per screen so "View more" opens the way you left it.
 */
object BrowsePrefs {
    private const val PREFS = "browse_prefs"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun profile(context: Context): Int =
        context.getSharedPreferences("profile_configuration_prefs", Context.MODE_PRIVATE).getInt("last_active_profile_id", 0)

    fun hideWatched(context: Context): Boolean = prefs(context).getBoolean("hide_watched.${profile(context)}", false)
    fun setHideWatched(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("hide_watched.${profile(context)}", on).apply()
    }

    fun sort(context: Context, screen: String): BrowseSort =
        prefs(context).getString("sort.${profile(context)}.$screen", null)
            ?.let { name -> BrowseSort.entries.firstOrNull { it.name == name } } ?: BrowseSort.POPULAR

    fun setSort(context: Context, screen: String, sort: BrowseSort) {
        prefs(context).edit().putString("sort.${profile(context)}.$screen", sort.name).apply()
    }

    /** Any other remembered choice, by name. */
    fun choice(context: Context, key: String): String? = prefs(context).getString("choice.${profile(context)}.$key", null)
    fun setChoice(context: Context, key: String, value: String) {
        prefs(context).edit().putString("choice.${profile(context)}.$key", value).apply()
    }
}

/**
 * A glass pill for sort and filter choices. OK cycles it; the label springs as it changes so the
 * press is felt even before the grid reorders.
 */
@Composable
fun BrowsePill(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: String? = null
) {
    var focused by remember { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.08f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "browse_pill_scale"
    )
    val fill by animateColorAsState(
        targetValue = when {
            focused -> Color(0xF2F4F9FF)
            active -> accent.copy(alpha = 0.28f)
            else -> Color(0x1FFFFFFF)
        },
        label = "browse_pill_fill"
    )
    val textColor by animateColorAsState(
        targetValue = if (focused) Color(0xFF0A1726) else if (active) Color.White else Color(0xFFB9C6D6),
        label = "browse_pill_text"
    )
    val shape = RoundedCornerShape(50)
    Text(
        text = if (leading != null) "$leading  $label" else label,
        color = textColor,
        fontSize = 14.sp,
        fontWeight = if (active || focused) FontWeight.SemiBold else FontWeight.Medium,
        maxLines = 1,
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChanged { focused = it.isFocused }
            .background(fill, shape)
            .border(1.dp, if (active && !focused) accent.copy(alpha = 0.7f) else Color(0x2EFFFFFF), shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 7.dp)
    )
}
