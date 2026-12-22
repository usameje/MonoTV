package tv.own.owntv.ui.components.mono

import androidx.compose.ui.unit.dp

/**
 * Every card size in one place. At the default UI Zoom (90%) a 1080p TV is about 1067 dp wide, where a
 * row shows 6 grid posters, 7–8 home posters, 4 landscape cards or 5 channels, plus part of the next one.
 */
object CardSizes {
    val posterWidth = 144.dp
    val posterHeight = 216.dp
    val homePosterWidth = 112.dp
    val homePosterHeight = 168.dp
    val landscapeWidth = 224.dp
    val landscapeHeight = 126.dp
    val channelWidth = 176.dp
    val channelHeight = 156.dp
    val channelLogoWidth = 96.dp
    val channelLogoHeight = 52.dp

    /** The Live page's compact card: 5 fill a row, and one row and most of the next show under the hero. */
    val liveChannelWidth = 176.dp
    val liveChannelHeight = 112.dp
    val liveLogoWidth = 88.dp
    val liveLogoHeight = 32.dp

    /** The logo beside a mark in a top corner: the widest quality badge fits next to it. */
    val liveLogoWidthWithMark = 68.dp
    val liveCardSidePadding = 12.dp

    /** From the card's edges to a mark in a corner: clear of the rounding. */
    val liveMarkEdge = 8.dp

    /** How much a focused card grows. The gap to its caption and its row's padding must cover it. */
    const val FOCUS_SCALE = 1.06f
    val focusBorder = 2.dp
}
