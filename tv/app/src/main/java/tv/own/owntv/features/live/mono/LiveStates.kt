package tv.own.owntv.features.live.mono

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.EmptyState
import tv.own.owntv.ui.shared.format.westernDigits

/** What stands in the cards' place. */
internal enum class LiveContent { CARDS, LOADING, LOCKED, NO_PLAYLIST, NOTHING_FOUND, ONLY_CATEGORIES, EMPTY, HOME_EMPTY;

    /** Whether it has a button for focus to go to. */
    val hasButton: Boolean get() = this == LOCKED || this == NO_PLAYLIST || this == NOTHING_FOUND || this == HOME_EMPTY

    /** There is no channel to show, so the hero names the list, Home or the search, and nothing plays. */
    val hasNoChannel: Boolean get() = this == NOTHING_FOUND || this == ONLY_CATEGORIES || this == EMPTY || this == HOME_EMPTY

    companion object {
        fun of(noPlaylist: Boolean, sealed: Boolean, cards: Int, loading: Boolean): LiveContent = when {
            noPlaylist -> NO_PLAYLIST
            // Before everything about its rows: a closed category does not even tell whether it has any.
            sealed -> LOCKED
            cards > 0 -> CARDS
            loading -> LOADING
            else -> EMPTY
        }

        /** Home with so many [rows]; null while they are read. */
        fun ofHome(noPlaylist: Boolean, rows: Int?): LiveContent = when {
            noPlaylist -> NO_PLAYLIST
            rows == null -> LOADING
            rows > 0 -> CARDS
            else -> HOME_EMPTY
        }

        /** A search with its [answer], null while it is read, and so many [cards] drawn of it. */
        fun ofSearch(noPlaylist: Boolean, answer: LiveAnswer?, cards: Int): LiveContent = when {
            noPlaylist -> NO_PLAYLIST
            answer == null -> LOADING
            answer.channels.ids.isNotEmpty() -> if (cards > 0) CARDS else LOADING
            answer.categories.isNotEmpty() -> ONLY_CATEGORIES
            else -> NOTHING_FOUND
        }
    }
}

/** How an empty [list] is filled; null for the provider's own lists. */
@StringRes
internal fun emptyListHint(list: LiveKey): Int? = when (list) {
    LiveKey.Favorites -> R.string.live_empty_favorites
    LiveKey.History -> R.string.live_empty_history
    else -> null
}

/** The picture of an empty [list]: its pill's own icon. */
internal fun emptyListIcon(list: LiveKey): OwnTVIcon = when (list) {
    LiveKey.Favorites -> OwnTVIcon.FAVORITE
    LiveKey.History -> OwnTVIcon.HISTORY
    else -> OwnTVIcon.LIVE_TV
}

/** Where keys lead from a message's button. */
internal class LiveStateExits(val above: () -> Unit, val start: () -> Unit)

/** The page's messages in the cards' place, with the one thing to do about them. */
@Composable
internal fun LiveStateMessage(
    content: LiveContent,
    list: LiveKey,
    category: String,
    query: String,
    button: FocusRequester,
    exits: LiveStateExits,
    onEnterPin: () -> Unit,
    onSearch: () -> Unit,
    onAddPlaylist: () -> Unit,
    onCategories: () -> Unit,
) {
    val keys = Modifier.focusRequester(button).stateKeys(exits)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when (content) {
            LiveContent.LOCKED -> EmptyState(
                title = stringResource(R.string.content_category_locked_placeholder),
                message = category,
                icon = OwnTVIcon.LOCK,
                actionLabel = stringResource(R.string.settings_customize_enter_pin),
                onAction = onEnterPin,
                buttonModifier = keys,
            )
            LiveContent.NO_PLAYLIST -> EmptyState(
                title = stringResource(R.string.content_no_channels_here),
                message = "",
                icon = OwnTVIcon.PLAYLIST,
                actionLabel = stringResource(R.string.setup_add_playlist),
                onAction = onAddPlaylist,
                buttonModifier = keys,
            )
            LiveContent.NOTHING_FOUND -> EmptyState(
                title = stringResource(R.string.content_no_channels_found, query.trim().westernDigits()),
                message = stringResource(R.string.search_empty_hint),
                icon = OwnTVIcon.SEARCH,
                actionLabel = stringResource(R.string.live_search_again),
                onAction = onSearch,
                buttonModifier = keys,
            )
            // The categories stand above it, so there is something to do.
            LiveContent.ONLY_CATEGORIES -> EmptyState(
                title = stringResource(R.string.content_no_channels_found, query.trim().westernDigits()),
                message = "",
                icon = OwnTVIcon.SEARCH,
            )
            LiveContent.EMPTY -> EmptyState(
                title = stringResource(R.string.content_no_channels_here),
                message = emptyListHint(list)?.let { stringResource(it) }.orEmpty(),
                icon = emptyListIcon(list),
            )
            LiveContent.HOME_EMPTY -> EmptyState(
                title = stringResource(R.string.content_no_channels_here),
                message = stringResource(R.string.live_home_empty),
                icon = OwnTVIcon.HOME,
                actionLabel = stringResource(R.string.content_category_browser_title),
                onAction = onCategories,
                buttonModifier = keys,
            )
            LiveContent.CARDS, LiveContent.LOADING -> Unit
        }
    }
}

/** Up and the start lead out; nothing lies the other two ways. */
@Composable
private fun Modifier.stateKeys(exits: LiveStateExits): Modifier {
    val layoutDirection = LocalLayoutDirection.current
    return onPreviewKeyEvent { e ->
        val way = e.key.horizontalDirection(layoutDirection)
        if (way == null && e.key != Key.DirectionUp && e.key != Key.DirectionDown) return@onPreviewKeyEvent false
        if (e.type == KeyEventType.KeyDown) {
            if (e.key == Key.DirectionUp) exits.above() else if (way == HorizontalDirection.START) exits.start()
        }
        true
    }
}
