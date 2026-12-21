package app.glaida.ui.common

import androidx.compose.ui.unit.dp

/**
 * Spacing used on every screen. Content inside a card, and the section header above it, start at [RowInset]
 * from the card's edge, so headers line up with the text below them.
 */
object Dimens {
    /** Page edges, and the vertical padding inside a card. */
    val Gutter = 16.dp
    /** Between blocks on a page. */
    val Gap = 12.dp
    /** Between items inside a block. */
    val Inner = 8.dp
    /** Horizontal padding of rows and content inside a card. */
    val RowInset = 20.dp
    /** Height of a page's main action button. */
    val ActionHeight = 56.dp
}
