package com.lumera.app.ui.motion

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyListPrefetchStrategy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * The scroll state for a row of cards inside a list of rows.
 *
 * When the list of rows scrolls, Compose builds the next row ahead of time in the spare moments
 * between frames, but out of the box only its first two cards. The rest were then built on the
 * very frame the row came into view: a whole row's pictures, titles and focus rings at once,
 * which on the TCL's slow CPU is the hitch felt when stepping down to a new row. Here the whole
 * screenful of cards is built ahead.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun rememberRowState(
    initialFirstVisibleItemIndex: Int = 0,
    initialFirstVisibleItemScrollOffset: Int = 0,
    cards: Int = ROW_CARDS
): LazyListState = rememberLazyListState(
    initialFirstVisibleItemIndex = initialFirstVisibleItemIndex,
    initialFirstVisibleItemScrollOffset = initialFirstVisibleItemScrollOffset,
    prefetchStrategy = remember(cards) { LazyListPrefetchStrategy(nestedPrefetchItemCount = cards) }
)

/** About a screen's width of cards in the widest rows. */
const val ROW_CARDS = 7
