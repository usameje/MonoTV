package tv.own.owntv.ui.format

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.ui.shared.format.westernDigits

/**
 * "1 h 42 min", or "48 min" under an hour: the one duration formatter of the VOD pages (facts line,
 * Resume · time left, episode cards), always in western digits so every label agrees.
 */
@Composable
internal fun vodRuntime(secs: Int): String {
    val h = secs / 3600
    val m = (secs % 3600) / 60
    val text = when {
        h > 0 && m == 0 -> stringResource(R.string.home_duration_hours, h)
        h > 0 -> stringResource(R.string.home_duration_hours_minutes, h, m)
        else -> stringResource(R.string.player_duration_minutes, m)
    }
    return text.westernDigits()
}

/**
 * The outlined quality badges for a title — "4K", "HDR10", "5.1" and the like.
 *
 * Both halves come from what the provider advertised in the item's own name, parsed at sync time:
 * [qualityRank] is the resolution ladder core assigns, and [advertisedCapabilities] is its
 * "•"-joined list of HDR and audio markers. They are technical tokens, not prose — "4K" is "4K" in
 * every language — so nothing here is translated.
 */
fun cinematicQualityBadges(qualityRank: Int, advertisedCapabilities: String?): List<String> = buildList {
    when (qualityRank) {
        5 -> add("8K")
        4 -> add("4K")
        3 -> add("1080p")
        2 -> add("720p")
        1 -> add("SD")
    }
    advertisedCapabilities?.split("•")?.forEach { it.trim().takeIf(String::isNotEmpty)?.let(::add) }
}
