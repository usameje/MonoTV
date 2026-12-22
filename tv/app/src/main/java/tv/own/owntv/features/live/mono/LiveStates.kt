package tv.own.owntv.features.live.mono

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
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.EmptyState
import tv.own.owntv.ui.shared.format.westernDigits

/** What stands in the cards' place. */
internal enum class LiveContent { CARDS, LOADING, LOCKED, NO_PLAYLIST, NOTHING_FOUND, EMPTY;

    /** Whether it has a button for focus to go to. */
    val hasButton: Boolean get() = this == LOCKED || this == NO_PLAYLIST || this == NOTHING_FOUND

    companion object {
        fun of(noPlaylist: Boolean, sealed: Boolean, cards: Int, loading: Boolean, searching: Boolean): LiveContent = when {
            noPlaylist -> NO_PLAYLIST
            // Before everything about its rows: a closed category does not even tell whether it has any.
            sealed -> LOCKED
            cards > 0 -> CARDS
            loading -> LOADING
            searching -> NOTHING_FOUND
            else -> EMPTY
        }
    }
}

/** The page's messages in the cards' place, with the one thing to do about them. */
@Composable
internal fun LiveStateMessage(
    content: LiveContent,
    category: String,
    query: String,
    button: FocusRequester,
    exits: LiveGridExits,
    onEnterPin: () -> Unit,
    onSearch: () -> Unit,
    onAddPlaylist: () -> Unit,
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
                message = "",
                icon = OwnTVIcon.SEARCH,
                actionLabel = stringResource(R.string.live_search_again),
                onAction = onSearch,
                buttonModifier = keys,
            )
            LiveContent.EMPTY -> EmptyState(stringResource(R.string.content_no_channels_here), "", icon = OwnTVIcon.LIVE_TV)
            LiveContent.CARDS, LiveContent.LOADING -> Unit
        }
    }
}

/** Up goes above the message and the start to the list; nothing lies the other two ways. */
@Composable
private fun Modifier.stateKeys(exits: LiveGridExits): Modifier {
    val layoutDirection = LocalLayoutDirection.current
    return onPreviewKeyEvent { e ->
        val way = e.key.horizontalDirection(layoutDirection)
        if (way == null && e.key != Key.DirectionUp && e.key != Key.DirectionDown) return@onPreviewKeyEvent false
        if (e.type == KeyEventType.KeyDown) {
            if (e.key == Key.DirectionUp) exits.above() else if (way == HorizontalDirection.START) exits.list()
        }
        true
    }
}
