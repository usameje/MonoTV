package tv.own.owntv.features.live

import androidx.compose.runtime.Immutable
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.CategoryLabel

/** A rail entry. Favorites/History carry an [icon] rendered inline before the title. */
@Immutable
data class LiveRailItem(
    val key: LiveKey,
    val title: String? = null,
    val icon: OwnTVIcon? = null,
    val providerName: String? = null,
    /** The playlist a folder belongs to: its mark in the Movies / Series category list. */
    val sourceId: Long? = null,
    /** Behind the Customize PIN (it shows a lock); [sealed] while this session has not opened it. */
    val locked: Boolean = false,
    val sealed: Boolean = false,
    /** The name to show, told apart from any equal one; null for the built-in lists. */
    val label: CategoryLabel? = null,
    /** Pinned to the top of the category list. */
    val favourite: Boolean = false,
)
