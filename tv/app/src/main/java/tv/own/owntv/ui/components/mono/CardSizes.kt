package tv.own.owntv.ui.components.mono

import androidx.compose.ui.unit.dp

/**
 * Every card size in one place. At 100% UI zoom a 1080p TV is about 1185 dp wide, where a row shows
 * 9 posters, 5 landscape cards or 6 channels, some rows with only a part of the last one.
 */
object CardSizes {
    val posterWidth = 144.dp
    val posterHeight = 216.dp
    val homePosterWidth = 112.dp
    val homePosterHeight = 168.dp

    /** The Movies and Series grid fills its width with cards of about this size: 9 columns at 100% zoom. */
    val gridPosterWidth = 112.dp
    val gridPosterHeight = 168.dp
    val landscapeWidth = 224.dp
    val landscapeHeight = 126.dp
    val channelWidth = 176.dp
    val channelHeight = 156.dp
    val channelLogoWidth = 96.dp
    val channelLogoHeight = 52.dp

    /** The Live page's compact card: 6 fill a row, and two or more whole rows show under the hero. */
    val liveChannelWidth = 176.dp
    val liveChannelHeight = 112.dp

    /** At most; the widest quality badge fits beside it in a top corner, whenever it comes (`logoWidth`). */
    val liveLogoWidth = 68.dp

    /** "FHD", measured in ui-shared's MonoLabelledNameTest. */
    val liveWidestBadge = 44.dp
    val liveLogoHeight = 32.dp
    val liveCardSidePadding = 12.dp

    /** From the card's edges to a mark in a corner: clear of the rounding. */
    val liveMarkEdge = 8.dp

    /** How much a focused card grows. The gap to its caption and its row's padding must cover it. */
    const val FOCUS_SCALE = 1.06f
    val focusBorder = 2.dp
}
