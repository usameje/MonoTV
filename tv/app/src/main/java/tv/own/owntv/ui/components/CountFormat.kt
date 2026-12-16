package tv.own.owntv.ui.components

import tv.own.owntv.ui.shared.format.formatCount as sharedFormatCount

/** Locale-aware grouped count for presentation helpers that cannot call Compose directly. */
fun formatCount(count: Int): String = sharedFormatCount(count)
