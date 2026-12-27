package tv.own.owntv.features.shell.host

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.mono.LIVE_SEARCH

/** The name and detail the category list shows for [key]; null for a built-in list, or one not listed. */
internal fun List<LiveRailItem>.titleOf(key: LiveKey?): CategoryLabel? = firstOrNull { it.key == key }?.label

/**
 * Favorites, History and a search have no provider name to show — their labels are UI strings, so the channel
 * overlay used to head both of them "All channels".
 */
@Composable
internal fun builtInListTitles(): (LiveKey?) -> String {
    // Read unconditionally and chosen by a plain function: a composable call skipped on one side of `?:`
    // changed the screen's group structure, and the player below — video surface and HUD — was rebuilt
    // whenever the channel browser's heading switched between a built-in rail and a named category.
    val favoritesTitle = stringResource(R.string.content_category_favorites)
    val historyTitle = stringResource(R.string.content_category_recently_watched)
    val catchupTitle = stringResource(R.string.content_catchup)
    val allChannelsTitle = stringResource(R.string.content_category_all_channels)
    val searchTitle = stringResource(R.string.common_search)
    return { key ->
        when (key) {
            LIVE_SEARCH -> searchTitle
            LiveKey.Favorites -> favoritesTitle
            LiveKey.History -> historyTitle
            LiveKey.Catchup -> catchupTitle
            else -> allChannelsTitle
        }
    }
}
