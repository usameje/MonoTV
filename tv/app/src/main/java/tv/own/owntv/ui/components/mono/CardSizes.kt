package tv.own.owntv.ui.components.mono

import androidx.compose.ui.unit.dp

/**
 * Every card size in one place. At the default UI Zoom (90%) a 1080p TV is about 1067 dp wide, where a
 * row shows 6 posters, 4 landscape cards or 5 channels, plus part of the next one.
 */
object CardSizes {
    val posterWidth = 144.dp
    val posterHeight = 216.dp
    val landscapeWidth = 224.dp
    val landscapeHeight = 126.dp
    val channelWidth = 176.dp
    val channelHeight = 156.dp
    val channelLogoWidth = 96.dp
    val channelLogoHeight = 52.dp

    /** Leaves the first row's title and the top of its cards showing under the tab bar. */
    val heroHeight = 300.dp

    /** How much a focused card grows. The gap to its caption and its row's padding must cover it. */
    const val FOCUS_SCALE = 1.06f
    val focusBorder = 2.dp
}
