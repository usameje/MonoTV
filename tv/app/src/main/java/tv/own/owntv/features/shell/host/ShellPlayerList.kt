package tv.own.owntv.features.shell.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.shell.components.PlayerListCategories
import tv.own.owntv.features.shell.components.PlayerListChannels
import tv.own.owntv.features.shell.components.PlayerListOverlay
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.ui.components.mono.SideListPaging

/** Opens the player's list on the channels CH± steps through. */
internal fun openPlayerList(state: ShellOverlayState, liveVm: LiveViewModel) {
    liveVm.openChannelBrowser()
    state.playerList = PlayerListPane.CHANNELS
}

/** Opens it on the channels watched last, or as [openPlayerList] does when there are none. */
internal fun openPlayerListOnRecent(state: ShellOverlayState, liveVm: LiveViewModel) {
    liveVm.openChannelBrowser()
    liveVm.peekCategory(LiveKey.History) {
        // The player may have been left while they loaded: a list opened now would block the next one.
        if (state.playerMode == PlayerMode.FULLSCREEN) state.playerList = PlayerListPane.CHANNELS
    }
}

/**
 * The live player's list over the video, wired to the channel browser of [LiveViewModel]: looking through it never
 * changes what CH± does, only watching a channel from it.
 */
@Composable
internal fun ShellPlayerList(state: ShellOverlayState, liveVm: LiveViewModel) {
    val pane = state.playerList
    if (pane == PlayerListPane.CLOSED) return
    val all by liveVm.railItems.collectAsStateWithLifecycle()
    val items = remember(all) { all.filterNot { it.sealed } }
    val counts by liveVm.railCounts.collectAsStateWithLifecycle()
    val channels by liveVm.peekChannels.collectAsStateWithLifecycle()
    val key by liveVm.peekKey.collectAsStateWithLifecycle()
    val zapTitle by liveVm.zapListTitle.collectAsStateWithLifecycle()
    val zapChannels by liveVm.zapChannels.collectAsStateWithLifecycle()
    val playing by liveVm.previewChannel.collectAsStateWithLifecycle()
    val programmes by liveVm.nowProgrammes.collectAsStateWithLifecycle()
    val favouriteIds by liveVm.favoriteIds.collectAsStateWithLifecycle()
    val builtInTitle = builtInListTitles()
    val noChannels = stringResource(R.string.content_no_channels_here)
    LaunchedEffect(channels, pane) {
        if (channels.isNotEmpty()) liveVm.ensureNowPlaying(channels)
        // Its last channel was just locked: an empty list has nothing to hold the focus.
        else if (pane == PlayerListPane.CHANNELS) state.playerList = PlayerListPane.CLOSED
    }

    // The list CH± steps through may come from a category that is no longer listed: its own title then.
    val title = items.titleOf(key) ?: CategoryLabel(zapTitle?.takeIf { channels == zapChannels } ?: builtInTitle(key))
    PlayerListOverlay(
        pane = pane,
        channels = PlayerListChannels(key, title, channels, playing?.id, programmes, favouriteIds),
        categories = PlayerListCategories(items, counts, key),
        entryChannelId = liveVm::peekEntryChannel,
        paging = rememberListPaging(),
        onMove = { move ->
            liveVm.cancelPeek()
            state.playerList = pane.after(move)
        },
        onPickCategory = { picked ->
            liveVm.peekCategory(picked) { shown ->
                if (!shown) state.showToast(noChannels)
                else if (state.playerList == PlayerListPane.CATEGORIES) state.playerList = PlayerListPane.CHANNELS
            }
        },
        onFocusChannel = { liveVm.rememberPeekFocus(it.id) },
        // The provider's guide of this one channel, when the stored guide has nothing for it.
        onRestOnChannel = liveVm::ensureChannelNowPlaying,
        onWatch = { liveVm.watchFromPeek(it); state.playerList = PlayerListPane.CLOSED },
        onMinute = liveVm::refreshNowPlaying,
    )
}

@Composable
private fun rememberListPaging(): SideListPaging {
    val settingsVm: SettingsViewModel = koinViewModel()
    val enabled by settingsVm.chNavEnabled.collectAsStateWithLifecycle()
    val upSkip by settingsVm.chNavUpSkip.collectAsStateWithLifecycle()
    val downSkip by settingsVm.chNavDownSkip.collectAsStateWithLifecycle()
    return SideListPaging(enabled, upSkip, downSkip)
}
