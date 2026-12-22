package tv.own.owntv.features.shell.host

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.shell.PlayerMode
import tv.own.owntv.features.shell.ShellViewModel
import tv.own.owntv.player.OwnTVPlayer

/**
 * The Multiview grid, its tile pickers, and the two ways it opens: from the player HUD
 * ([ShellOverlayState.openMultiview]) and from channels kept in the Live list. Always composed, so its
 * flows and effects live as long as the shell does.
 */
@Composable
internal fun ShellMultiview(state: ShellOverlayState, directTuneEnabled: Boolean) {
    var multiview by state::multiview
    var multiviewPickFor by state::multiviewPickFor
    val shellVm = koinViewModel<ShellViewModel>()
    var playerMode by shellVm.playerMode
    val zapSource by shellVm.zapSource
    val liveVm = koinViewModel<LiveViewModel>()
    val player = koinInject<OwnTVPlayer>()
    val settingsRepo = koinInject<SettingsRepository>()
    val multiviewEnabled by settingsRepo.multiviewEnabled.collectAsStateWithLifecycle(false)
    val multiviewTileCount by settingsRepo.multiviewTiles.collectAsStateWithLifecycle(
        tv.own.owntv.core.live.DEFAULT_MULTIVIEW_TILES,
    )
    val enginePool = koinInject<tv.own.owntv.player.LiveEnginePool>()
    val streamRegistry = koinInject<tv.own.owntv.core.live.OpenStreamRegistry>()
    val gate = koinInject<tv.own.owntv.core.categorylock.PlaybackGate>()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // The pool outlives this composable (it is app-wide), the grid state does not. If the shell is torn
    // down with the grid up, release its engines and stream claims, or they play on as ghosts that
    // refuse later tiles and recordings.
    val currentMultiview by rememberUpdatedState(multiview)
    DisposableEffect(Unit) {
        onDispose { currentMultiview?.releaseAll() }
    }
    // Channels kept from the Live list (the second way into the grid). Pressing play on any channel is
    // what says "now": the grid opens with them already in it, and the selection is spent.
    val multiviewSelection by liveVm.multiviewSelection.collectAsStateWithLifecycle()
    val previewChannel by liveVm.previewChannel.collectAsStateWithLifecycle()
    val zapChannels by liveVm.zapChannels.collectAsStateWithLifecycle()
    val zapListTitle by liveVm.zapListTitle.collectAsStateWithLifecycle()
    val zapListKey by liveVm.zapListKey.collectAsStateWithLifecycle()
    val builtInListTitle = builtInListTitles()
    val showCategoryBrowser by liveVm.showCategoryBrowser.collectAsStateWithLifecycle()
    val railItems by liveVm.railItems.collectAsStateWithLifecycle()
    val browserRailItems = remember(railItems) { railItems.filterNot { it.sealed } }
    val browserRailCounts by liveVm.railCounts.collectAsStateWithLifecycle()
    val overlayProgrammes by liveVm.nowProgrammes.collectAsStateWithLifecycle()
    val overlayFavoriteIds by liveVm.favoriteIds.collectAsStateWithLifecycle()
    val overlayPlaylistMarks by liveVm.playlistMarks.collectAsStateWithLifecycle()

    /**
     * Turn the channel on screen into tile 1 of the grid, with [extra] filling the tiles after it.
     *
     * The fullscreen stream is stopped first, always: tile 1 opens an engine of its own, and a
     * playlist that allows two streams would otherwise be asked for three. The live tune goes with
     * it — a tune still opening, or a ladder that sees its engine stop, would start one behind the grid.
     * Channels the gate does not allow (kept before their category was locked, say) get no tile.
     */
    val openMultiview: suspend (ChannelEntity?, List<ChannelEntity>) -> Unit = open@{ screen, kept ->
        val first = screen?.takeIf { gate.allows(it.categoryId) }
        val extra = kept.filter { gate.allows(it.categoryId) }
        if (multiview != null) return@open
        liveVm.clearLiveOnExo()
        liveVm.previewEngine.stop()
        player.stop()
        val grid = tv.own.owntv.features.multiview.MultiviewState(
            pool = enginePool,
            registry = streamRegistry,
            live = liveVm,
            maxTiles = multiviewTileCount,
        )
        var tile = 0
        first?.let { grid.fill(tile++, it) }
        // Channels kept with "Add to Multiview" grow the grid as they are placed, up to the ceiling —
        // the user asked for these by name, so they are the one case that sizes the grid itself.
        extra.filter { it.id != first?.id }.forEach { channel ->
            if (tile >= grid.tiles.size) grid.addTile()
            if (tile < grid.tiles.size) grid.fill(tile++, channel)
        }
        liveVm.clearMultiviewSelection()
        multiview = grid
    }
    state.newGrid = { first -> scope.launch { openMultiview(first, emptyList()) } }
    // The kept selection is spent the moment a channel actually starts playing full screen: that
    // press is the "and now open it" the plan describes, and nothing else in the app claims it.
    LaunchedEffect(playerMode, previewChannel?.id, multiviewSelection.size) {
        if (multiviewEnabled &&
            multiview == null &&
            multiviewSelection.isNotEmpty() &&
            playerMode == PlayerMode.FULLSCREEN &&
            zapSource == MainSection.LIVE_TV &&
            previewChannel != null
        ) {
            openMultiview(previewChannel, multiviewSelection)
        }
    }

    multiview?.let { grid ->
        val zapOverlayTitle = browserRailItems.titleOf(zapListKey) ?: CategoryLabel(zapListTitle ?: builtInListTitle(zapListKey))
        tv.own.owntv.features.multiview.MultiviewScreen(
            state = grid,
            // Categories first, then that category's channels. The player's overlay starts at the
            // channels because it already has one playing and its category is the obvious place to
            // look; an empty tile has no such context, and a flat list of every channel across
            // every playlist is tens of thousands of rows to scroll.
            onPickChannel = { tile -> multiviewPickFor = tile; liveVm.showCategories() },
            onFullscreen = { channel ->
                scope.launch {
                    gate.run(channel.categoryId) {
                        grid.releaseAll()
                        multiview = null
                        multiviewPickFor = null
                        liveVm.ensurePlaying(channel)
                        playerMode = PlayerMode.FULLSCREEN
                    }
                }
            },
            // Leaving the grid leaves *playback*, by design.
            //
            // It used to promote the focused tile to full screen, which is what the plan asked for.
            // In use that is wrong twice over: a grid of four is put away by someone who has
            // finished watching, and being handed one of the four full screen means a stream is
            // still running and still costing a connection when the user believes they closed
            // everything. Back now lands on the Live TV list, with nothing playing.
            onExit = {
                grid.releaseAll()
                multiview = null
                multiviewPickFor = null
                state.playback.exitPlayer()
            },
            modifier = Modifier.fillMaxSize(),
        )
        // Filling a tile reuses the very list the Live screen and the in-player overlay use, so the
        // categories, ordering and hidden channels can never disagree between them.
        multiviewPickFor?.let { tile ->
            if (showCategoryBrowser) {
                // Step one, and where the picker always starts: every Live TV category across every
                // playlist, so a tile can be filled from a playlist the user was not browsing —
                // which is the whole point of the grid. Back here leaves the picker entirely.
                tv.own.owntv.features.shell.components.CategoryBrowserOverlay(
                    railItems = browserRailItems,
                    railCounts = browserRailCounts,
                    currentKey = grid.tiles.getOrNull(tile)?.channel?.categoryId?.let { tv.own.owntv.core.live.LiveKey.Folder(it) },
                    onSelect = { key -> liveVm.loadChannelsForCategory(key) },
                    onDismiss = { liveVm.hideCategoryBrowser(); multiviewPickFor = null },
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (zapChannels.isNotEmpty()) {
                tv.own.owntv.features.shell.components.ChannelListOverlay(
                    channels = zapChannels,
                    currentId = grid.tiles.getOrNull(tile)?.channel?.id,
                    title = zapOverlayTitle,
                    showNumbers = directTuneEnabled,
                    nowProgrammes = overlayProgrammes,
                    onMinute = liveVm::refreshNowPlaying,
                    favoriteIds = overlayFavoriteIds,
                    playlistMarks = overlayPlaylistMarks,
                    alignEnd = true,
                    // Step two: that category's channels. Back goes up to the categories rather than
                    // out, so a wrong turn costs one press instead of starting again.
                    onOpenCategories = { liveVm.showCategories() },
                    onSelect = { channel ->
                        scope.launch {
                            gate.run(channel.categoryId) {
                                // The grid may have closed while the locks were read.
                                if (multiview === grid) { grid.fill(tile, channel); multiviewPickFor = null }
                            }
                        }
                    },
                    onDismiss = { liveVm.showCategories() },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                // A category that turns out to be empty must not leave the picker with nothing
                // drawn: Back would fall past it to the grid's own handler and close Multiview
                // altogether. Go back to the categories instead, which is where the user was.
                LaunchedEffect(Unit) { liveVm.showCategories() }
            }
        }
    }
}
