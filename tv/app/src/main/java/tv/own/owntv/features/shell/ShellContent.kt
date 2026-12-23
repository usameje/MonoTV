package tv.own.owntv.features.shell

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.downloads.DownloadsScreen
import tv.own.owntv.features.epg.EpgScreen
import tv.own.owntv.features.home.HomeViewModel
import tv.own.owntv.features.live.LiveScreen
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.movies.MoviesScreen
import tv.own.owntv.features.search.SearchScreen
import tv.own.owntv.features.search.SearchViewModel
import tv.own.owntv.features.series.SeriesScreen
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.shell.components.SettingsScreen
import tv.own.owntv.features.shell.host.PlayerMode
import tv.own.owntv.features.shell.host.ShellHostScope
import tv.own.owntv.player.OwnTVPlayer
import tv.own.owntv.player.playJellyfinFiles
import tv.own.owntv.player.playJellyfinMusic
import tv.own.owntv.player.playLocalFiles

/**
 * What the screens of a shell need and keep, whichever navigation is around them: their view models, the
 * one-shot requests between them, the way back to Search and each screen's entry hook. A shell remembers
 * one above its browse UI, so it outlives a full-screen player.
 */
@Stable
internal class ShellContentState(
    val host: ShellHostScope,
    val scope: CoroutineScope,
    val shellVm: ShellViewModel,
    val homeVm: HomeViewModel,
    val movieVm: MovieViewModel,
    val seriesVm: SeriesViewModel,
    val searchVm: SearchViewModel,
    val liveVm: LiveViewModel,
    val epgVm: tv.own.owntv.features.epg.EpgViewModel,
    continueLookup: tv.own.owntv.features.home.ContinueLookup,
) {
    val continueActions = ContinueActions(this, continueLookup)

    /** The caller's latest; set on every composition by [rememberShellContentState]. */
    lateinit var onSelectSection: (MainSection) -> Unit

    // Deep-link: the Guide's "Add EPG" button switches to Settings and opens EPG Sources → add.
    var openEpgAdd by mutableStateOf(false)
    // Files' "Add Jellyfin server": Settings opens on Sources with the add form up.
    var openSourceAdd by mutableStateOf(false)
    var searchReturn by mutableStateOf<MainSection?>(null)
    var restoreTrendingSearchFocus by mutableStateOf(false)
    var trendingSearchActive by mutableStateOf(false)
    // More › Settings opens Settings at a group, or with its search open.
    var settingsStart by mutableStateOf<tv.own.owntv.features.shell.components.SettingsStart?>(null)
    val homeFirstRowFocus = FocusRequester()
    var homeEntry by mutableStateOf<(() -> Boolean)?>(null)
    // The guide's entry hook: the TV Guide, or Live TV in Guide view (null while Live TV shows its list).
    var guideEntry by mutableStateOf<(() -> Boolean)?>(null)
    var vodEntry by mutableStateOf<(() -> Boolean)?>(null)
    var downloadsEntry by mutableStateOf<(() -> Boolean)?>(null)
    var filesEntry by mutableStateOf<(() -> Boolean)?>(null)
    var filesLastPlayed by mutableStateOf<String?>(null)
    var searchEntry by mutableStateOf<(() -> Boolean)?>(null)
    // Search opened from the rail leaves focus there, like every section; the remote's Search key,
    // Home's trending search and the way back from a "Go to" go straight into it.
    var searchTakesFocus by mutableStateOf(true)
    var moreEntry by mutableStateOf<(() -> Boolean)?>(null)
    var sportsEntry by mutableStateOf<(() -> Boolean)?>(null)

    // Top-tab shell: Favourites and History, their entry hook, and the item played or opened there.
    var libraryEntry by mutableStateOf<(() -> Boolean)?>(null)
    var libraryItem by mutableStateOf<LibraryItem?>(null)

    // More's and Library's play and open actions: the paths Home uses, so the engine ladder, resume and
    // Continue all apply.
    fun playChannel(id: Long) {
        scope.launch { if (liveVm.ensurePlayingByIdAsync(id)) host.playback.openFullscreen(MainSection.LIVE_TV) }
    }

    fun playMovie(id: Long, positionMs: Long) {
        scope.launch { movieVm.playByIdAsync(id, positionMs) { host.playback.openFullscreen(MainSection.MOVIES) } }
    }

    fun playEpisode(seriesId: Long, episodeId: Long, positionMs: Long) {
        scope.launch {
            seriesVm.playFromHomeAsync(seriesId, episodeId, positionMs) { host.playback.openFullscreen(MainSection.SERIES) }
        }
    }

    fun openMovie(id: Long) = openDetachedMovieById(id)

    fun openSeries(id: Long) = openDetachedSeriesById(id)

    /** The hook that moves focus into [section]'s screen, or null when it has none. */
    fun entryFor(section: MainSection): (() -> Boolean)? = when (section) {
        MainSection.HOME -> homeEntry
        MainSection.EPG, MainSection.LIVE_TV -> guideEntry
        MainSection.MOVIES, MainSection.SERIES -> vodEntry
        MainSection.DOWNLOADS -> if (shellVm.libraryPage.value != null) libraryEntry else downloadsEntry
        MainSection.FILES -> filesEntry
        MainSection.SEARCH -> searchEntry
        MainSection.MORE -> moreEntry
        MainSection.SPORTS -> sportsEntry
        else -> null
    }

    fun returnToSearch() {
        searchReturn = null
        searchTakesFocus = true
        onSelectSection(MainSection.SEARCH)
    }

    /** One function for as long as the shell lives, so the Live page registers its way in once. */
    val liveEntryHook: ((() -> Boolean)?) -> Unit = { guideEntry = it }

    /** Closes any open Movie or Series details stack. */
    fun closeAllDetails() {
        movieVm.closeAllMovies()
        seriesVm.closeAllSeries()
    }

    /** A remote shortcut is about to open [section]. */
    fun onShortcutSection(section: MainSection) {
        closeAllDetails()
        if (section == MainSection.SEARCH) {
            searchVm.setQuery("")
            trendingSearchActive = false
            restoreTrendingSearchFocus = false
            searchTakesFocus = true
        }
    }
}

@Composable
internal fun rememberShellContentState(host: ShellHostScope, onSelectSection: (MainSection) -> Unit): ShellContentState {
    val scope = rememberCoroutineScope()
    // Held by the Activity-scoped ShellViewModel, so a recreation (a script-family language switch)
    // does not close a film that is playing.
    val shellVm = org.koin.androidx.compose.koinViewModel<ShellViewModel>()
    val homeVm = org.koin.androidx.compose.koinViewModel<HomeViewModel>()
    val movieVm = org.koin.androidx.compose.koinViewModel<MovieViewModel>()
    val seriesVm = org.koin.androidx.compose.koinViewModel<SeriesViewModel>()
    val searchVm = org.koin.androidx.compose.koinViewModel<SearchViewModel>()
    // Same activity-scoped instances the Live/Guide screens use — lets the fullscreen HUD zap channels
    // up/down (CH+/CH-). Guide tunes start through LiveViewModel too (they set zapSource = LIVE_TV), so
    // there is exactly ONE zap path: liveVm's. The Guide keeps its own EpgViewModel only for the grid.
    val liveVm = org.koin.androidx.compose.koinViewModel<LiveViewModel>()
    val epgVm = org.koin.androidx.compose.koinViewModel<tv.own.owntv.features.epg.EpgViewModel>()
    val continueLookup = koinInject<tv.own.owntv.features.home.ContinueLookup>()
    val state = remember(host) {
        ShellContentState(host, scope, shellVm, homeVm, movieVm, seriesVm, searchVm, liveVm, epgVm, continueLookup)
    }
    state.onSelectSection = onSelectSection
    return state
}

/** Which profile and playlist the Home feed was last asked for, and the player mode seen last. Not state: nothing draws from it. */
private class FeedLoadMemo {
    var loadedFor: Pair<Long?, Long>? = null
    var lastPlayerMode: PlayerMode = PlayerMode.NONE
}

/** What runs beside the screens: start-up requests and pre-warming, previews, and the way back to Search. */
@Composable
internal fun ShellContentEffects(
    state: ShellContentState,
    selectedSection: MainSection,
    activeProfileId: Long?,
    activePlaylistId: Long,
    detailsOpen: Boolean = false,
    /** The old guide's list of every channel, read ahead; the new interface has no use for it. */
    preloadGuide: Boolean = true,
) = with(state) {
    val playerMode by shellVm.playerMode
    // Setup's "Add a TV guide" lands on the same page once the shell is up.
    LaunchedEffect(Unit) {
        if (PendingShellRequest.addEpg) {
            PendingShellRequest.addEpg = false
            openEpgAdd = true
            onSelectSection(MainSection.SETTINGS)
        }
    }
    // "Prefer EPG logos": start following the setting once, here rather than in Application.onCreate —
    // the store queries nothing at all while the toggle is off, so cold start stays free of EPG reads.
    val settingsRepo = koinInject<tv.own.owntv.core.settings.SettingsRepository>()
    val epgDaoForLogos = koinInject<tv.own.owntv.core.database.dao.EpgDao>()
    val customizeForLogos = koinInject<tv.own.owntv.core.customize.CustomizationStore>()
    val guideFilterForLogos = koinInject<tv.own.owntv.core.epg.GuideSourceFilter>()
    val logoScope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        tv.own.owntv.core.epg.EpgLogoStore.start(logoScope, settingsRepo, epgDaoForLogos, customizeForLogos, guideFilterForLogos)
    }
    // Movies/Series/Live load on first open via their reactive Paging flows — their indexed first page is
    // cheap, so they need NO preloading (a Live-TV-only user pays nothing for them). The TV Guide is the ONE
    // exception: load() pulls every guide channel + a programme window, which is heavy enough that doing it on
    // open felt slow. So warm EPG in the background shortly after the shell renders — opening the Guide is then
    // instant, matching how it behaved before. (EpgScreen also calls load() on mount, so this is a pure pre-warm
    // and is skipped if the user is already on EPG.)
    LaunchedEffect(Unit) {
        if (!preloadGuide) return@LaunchedEffect
        kotlinx.coroutines.delay(1_200)
        if (selectedSection != MainSection.EPG) { tv.own.owntv.core.util.Perf.stamp("epg-preload"); epgVm.load() }
    }

    // Stop a leftover live preview when you leave the Live section or the Guide, which previews through it
    // too (but never while fullscreen/mini plays).
    // The preview runs on the ExoPlayer live engine, not mpv: stopping only mpv here (as when the preview
    // was mpv) left it decoding and holding a provider connection after a shortcut or deep link out.
    LaunchedEffect(selectedSection, playerMode, detailsOpen) {
        if (selectedSection != MainSection.LIVE_TV && selectedSection != MainSection.EPG && playerMode == PlayerMode.NONE) liveVm.stopPreview()
        if (selectedSection != MainSection.HOME || playerMode != PlayerMode.NONE || detailsOpen) homeVm.stopPreview()
    }

    // Movies and Series read their Continue watching row from this same feed, but do not reload it on
    // every tab focus: they load it once per profile and playlist, again when the player closes (when a
    // resume point may have moved), and otherwise follow HomeViewModel's own resume-point observer.
    val feedLoad = remember { FeedLoadMemo() }
    LaunchedEffect(selectedSection, playerMode, activeProfileId, activePlaylistId) {
        val profileOk = activeProfileId?.let { it >= 0 } == true
        val key = activeProfileId to activePlaylistId
        val hubTab = selectedSection == MainSection.MOVIES || selectedSection == MainSection.SERIES
        val playerClosed = feedLoad.lastPlayerMode != PlayerMode.NONE && playerMode == PlayerMode.NONE
        feedLoad.lastPlayerMode = playerMode
        if (!profileOk || playerMode != PlayerMode.NONE) return@LaunchedEffect
        if (selectedSection == MainSection.HOME || (hubTab && (playerClosed || feedLoad.loadedFor != key))) {
            feedLoad.loadedFor = key
            if (playerClosed) homeVm.refreshAfterPlayback(activeProfileId) else homeVm.refresh(activeProfileId)
        }
    }

    // The section a Search channel jump opened ("Go to"), so the first Back there returns to Search.
    // Movie and Series details stay detached over their origin section and never set searchReturn.
    LaunchedEffect(selectedSection) {
        if (selectedSection != MainSection.SEARCH && selectedSection != searchReturn) searchReturn = null
    }
}

/**
 * The screen of [selectedSection]. [contentStart] is the start padding of the screens that take one;
 * [onContentFocused] is called when focus is in the screen.
 */
@Composable
internal fun ShellContent(
    state: ShellContentState,
    selectedSection: MainSection,
    contentStart: Dp,
    onContentFocused: () -> Unit,
    uiZoomPercent: Int,
    onSetZoom: (Int) -> Unit,
    fontCustomization: tv.own.owntv.core.theme.FontCustomization,
    onSetFontCustomization: (tv.own.owntv.core.theme.FontCustomization) -> Unit,
    profileName: String,
    avatarId: Int,
    avatarPath: String,
    onSwitchProfile: () -> Unit,
    /** More as the top-tab shell has it; null under the dock. */
    topTabsMore: tv.own.owntv.features.more.TopTabsMore? = null,
    /** Top-tab host when rendered inside [MonoShell]; null under the dock. */
    monoHome: tv.own.owntv.features.shell.mono.MonoHomeHost? = null,
    /** Unified Live TV + EPG host when rendered inside [MonoShell]; null under legacy [OwnTVShell]. */
    monoLive: tv.own.owntv.features.live.mono.MonoLiveHost? = null,
    /** Redesigned Movies & Series browse host when rendered inside [MonoShell]; null under legacy [OwnTVShell]. */
    monoBrowse: tv.own.owntv.features.vod.mono.MonoBrowseHost? = null,
    /** A full-bleed details page sits over this screen: the hero's trailer must not run under it. */
    detailsFullBleed: Boolean = false,
    openedMovie: MovieEntity? = null,
    openedSeries: SeriesEntity? = null,
) = with(state) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val player = koinInject<OwnTVPlayer>()
    val remoteFiles = koinInject<tv.own.owntv.core.files.RemoteFiles>()
    val gate = koinInject<tv.own.owntv.core.categorylock.PlaybackGate>()
    val fileCategories = koinInject<tv.own.owntv.core.categorylock.FileCategories>()
    var playerMode by shellVm.playerMode
    // Which section armed the current fullscreen stream — picks whose channel list CH+/CH- step through.
    var zapSource by shellVm.zapSource
    // One-shot: set when leaving the player so the returning browse screen re-focuses the item you played.
    var restoreFocus by host::restoreFocus
    val playlistLabel = host.playlistLabel
    // Home's Live sports row opens a match page through the same request the player's Match button uses.
    val sportsMatchRequests = koinInject<tv.own.owntv.features.sports.SportsPlayback>()
    // Every change of the player's mode is the host's; these names are what the screens' wiring calls.
    fun openFullscreen(source: MainSection = selectedSection) = host.playback.openFullscreen(source)
    // Live TV's view (List / Guide), and how a guide — the TV Guide or Live TV's Guide view —
    // starts a channel or an archive programme: through LiveViewModel, the one live path.
    val liveView by liveVm.liveView.collectAsStateWithLifecycle()
    val guidePlayChannel: (ChannelEntity, List<ChannelEntity>, tv.own.owntv.core.live.LiveKey) -> Unit = { ch, channels, key ->
        liveVm.watchFromGuide(ch, channels, key) {
            restoreFocus = false
            zapSource = MainSection.LIVE_TV
            homeVm.stopPreview()
            // Live TV set to play externally → the channel went to another app;
            // don't mount the fullscreen player over it.
            if (playerMode != PlayerMode.MINI && !liveVm.externalPlayerOn.value) playerMode = PlayerMode.FULLSCREEN
        }
    }
    val guidePlayCatchup: (ChannelEntity, tv.own.owntv.core.database.entity.EpgProgrammeEntity) -> Unit = { ch, prog ->
        liveVm.playCatchupProgramme(ch, prog) {
            restoreFocus = false
            zapSource = MainSection.LIVE_TV
            homeVm.stopPreview()
            if (playerMode != PlayerMode.MINI) playerMode = PlayerMode.FULLSCREEN
        }
    }

        when {
            // More — the hub the rail's last item opens. Settings is a row in it.
            selectedSection == MainSection.MORE -> tv.own.owntv.features.more.MoreScreen(
                profileName = profileName.ifBlank { stringResource(R.string.common_own_tv_user) },
                playlistLabel = playlistLabel,
                avatarId = avatarId,
                avatarPath = avatarPath,
                onSwitchProfile = onSwitchProfile,
                onPickAvatar = { host.openAvatarPicker() },
                onOpenSettings = { group, search ->
                    settingsStart = tv.own.owntv.features.shell.components.SettingsStart(group, search)
                    onSelectSection(MainSection.SETTINGS)
                },
                onPlayChannel = ::playChannel,
                onPlayMovie = ::playMovie,
                onPlayEpisode = ::playEpisode,
                onOpenSeries = ::openSeries,
                onChildFocused = { onContentFocused() },
                onEntryHook = { moreEntry = it },
                restoreFocus = restoreFocus,
                onRestored = { restoreFocus = false },
                topTabs = topTabsMore,
                modifier = Modifier
                    .fillMaxSize()
                    .onFocusChanged { if (it.hasFocus) onContentFocused() }
                    .focusGroup(),
            )

            selectedSection == MainSection.SETTINGS -> tv.own.owntv.features.settings.lock.SettingsPinGate(onDismiss = { settingsStart = null; openEpgAdd = false; openSourceAdd = false; restoreFocus = true; onSelectSection(shellVm.sectionToLeaveLockedSettings()) }) { SettingsScreen(
                uiZoomPercent = uiZoomPercent,
                onSetZoom = onSetZoom,
                fontCustomization = fontCustomization,
                onSetFontCustomization = onSetFontCustomization,
                onOpenPlaylist = {},
                // Settings is reached through More now, so Back out of its root goes
                // back there rather than to the rail — one level out, not two.
                onBack = { restoreFocus = true; onSelectSection(MainSection.MORE) },
                openEpgAdd = openEpgAdd,
                onEpgAddConsumed = { openEpgAdd = false },
                openSourceAdd = openSourceAdd,
                onSourceAddConsumed = { openSourceAdd = false },
                start = settingsStart,
                onStartConsumed = { settingsStart = null },
                onOpenSportsTeam = { t ->
                    sportsMatchRequests.pendingTeam.value = t
                    onSelectSection(MainSection.SPORTS)
                },
                modifier = Modifier
                    .fillMaxSize()
                    .onFocusChanged { if (it.hasFocus) onContentFocused() }
                    .focusGroup(),
            ) }

            selectedSection == MainSection.HOME -> ShellHome(
                state = state,
                monoHome = monoHome,
                contentStart = contentStart,
                onContentFocused = onContentFocused,
                openFullscreen = ::openFullscreen,
                detailsFullBleed = detailsFullBleed,
            )

            selectedSection == MainSection.SEARCH -> SearchScreen(
                vm = searchVm,
                liveVm = liveVm,
                previewEnabled = playerMode == PlayerMode.NONE,
                // Movies and Series open detached above Search without switching tabs; channels reveal in Live TV.
                onOpenSeries = { series -> openDetachedSeries(series) },
                onGoToChannel = { ch ->
                    restoreFocus = false
                    if (liveView == tv.own.owntv.core.settings.SettingsRepository.LiveView.GUIDE) {
                        liveVm.setLiveView(tv.own.owntv.core.settings.SettingsRepository.LiveView.LIST)
                    }
                    liveVm.revealChannel(ch)
                    searchReturn = MainSection.LIVE_TV
                    onSelectSection(MainSection.LIVE_TV)
                },
                onGoToMovie = { movie -> openDetachedMovie(movie) },
                onChildFocused = { onContentFocused() },
                returnToHomeOnBack = trendingSearchActive,
                onReturnToHome = {
                    trendingSearchActive = false
                    restoreTrendingSearchFocus = true
                    restoreFocus = false
                    onSelectSection(MainSection.HOME)
                },
                focusOnOpen = searchTakesFocus,
                onEntryHook = { searchEntry = it },
                modifier = Modifier.fillMaxSize(),
            )

            (selectedSection == MainSection.LIVE_TV || selectedSection == MainSection.EPG) && monoLive != null -> tv.own.owntv.features.live.mono.MonoLiveScreen(
                monoLive = monoLive,
                calls = tv.own.owntv.features.live.mono.LivePageCalls(
                    previewEnabled = playerMode == PlayerMode.NONE,
                    restoreFocus = restoreFocus,
                    onRestored = { restoreFocus = false },
                    onPlayChannel = guidePlayChannel,
                    onPlayCatchup = guidePlayCatchup,
                    onOpenFullscreen = { openFullscreen(MainSection.LIVE_TV) },
                    onEntryHook = liveEntryHook,
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .onFocusChanged { if (it.hasFocus) onContentFocused() }
                    .focusGroup(),
            )

            selectedSection == MainSection.LIVE_TV && liveView == tv.own.owntv.core.settings.SettingsRepository.LiveView.GUIDE -> EpgScreen(
                onPlayChannel = guidePlayChannel,
                onPlayCatchup = guidePlayCatchup,
                onAddEpg = { openEpgAdd = true; onSelectSection(MainSection.SETTINGS) },
                previewEnabled = playerMode == PlayerMode.NONE,
                liveMode = true,
                onEntryHook = { guideEntry = it },
                onListView = { liveVm.setLiveView(tv.own.owntv.core.settings.SettingsRepository.LiveView.LIST) },
                restoreFocus = restoreFocus,
                onRestored = { restoreFocus = false },
                modifier = Modifier
                    .fillMaxSize()
                    .onFocusChanged { if (it.hasFocus) onContentFocused() }
                    .focusGroup(),
            )

            selectedSection == MainSection.LIVE_TV -> LiveScreen(
                onFullscreen = { openFullscreen() },
                onOpenGuide = { liveVm.setLiveView(tv.own.owntv.core.settings.SettingsRepository.LiveView.GUIDE) },
                onChildFocused = { onContentFocused() },
                previewEnabled = playerMode == PlayerMode.NONE,
                restoreFocus = restoreFocus,
                onRestored = { restoreFocus = false },
                modifier = Modifier.fillMaxSize(),
            )

            selectedSection == MainSection.MOVIES && monoBrowse != null -> tv.own.owntv.features.vod.mono.MonoMoviesBrowseScreen(
                monoBrowse = monoBrowse,
                restoreFocus = restoreFocus,
                onRestored = { restoreFocus = false },
                onEntryHook = { vodEntry = it },
                modifier = Modifier.fillMaxSize(),
            )

            selectedSection == MainSection.MOVIES -> MoviesScreen(
                onFullscreen = { openFullscreen() },
                onChildFocused = { onContentFocused() },
                restoreFocus = restoreFocus,
                onRestored = { restoreFocus = false },
                onEntryHook = { vodEntry = it },
                openedMovie = openedMovie,
                modifier = Modifier.fillMaxSize(),
            )

            selectedSection == MainSection.SERIES && monoBrowse != null -> tv.own.owntv.features.vod.mono.MonoSeriesBrowseScreen(
                monoBrowse = monoBrowse,
                restoreFocus = restoreFocus,
                onRestored = { restoreFocus = false },
                onEntryHook = { vodEntry = it },
                modifier = Modifier.fillMaxSize(),
            )

            selectedSection == MainSection.SERIES -> SeriesScreen(
                onFullscreen = { openFullscreen() },
                onChildFocused = { onContentFocused() },
                restoreFocus = restoreFocus,
                onRestored = { restoreFocus = false },
                onEntryHook = { vodEntry = it },
                openedSeries = openedSeries,
                modifier = Modifier.fillMaxSize(),
            )

            selectedSection == MainSection.DOWNLOADS -> DownloadsScreen(
                onFullscreen = { openFullscreen() },
                onChildFocused = { onContentFocused() },
                onOpenGuide = { onSelectSection(MainSection.EPG) },
                restoreFocus = restoreFocus,
                onRestored = { restoreFocus = false },
                onEntryHook = { downloadsEntry = it },
                contentStart = contentStart,
                modifier = Modifier.fillMaxSize(),
            )

            selectedSection == MainSection.FILES -> tv.own.owntv.features.files.FilesScreen(
                contentStart = contentStart,
                active = playerMode != PlayerMode.FULLSCREEN,
                restoreFocus = restoreFocus,
                lastPlayedPath = filesLastPlayed,
                onRestored = { restoreFocus = false },
                onChildFocused = { onContentFocused() },
                onEntryHook = { filesEntry = it },
                player = player,
                onMusicPlay = { source, tracks, selected, position ->
                    openFullscreen(MainSection.FILES)
                    liveVm.stopPreview()
                    player.playJellyfinMusic(source, tracks, selected, position)
                    playerMode = PlayerMode.AUDIO_HUD
                },
                onPlayJellyfin = { source, entries, file, position ->
                    openFullscreen(MainSection.FILES)
                    liveVm.stopPreview()
                    player.playJellyfinFiles(source.id, entries, file, position)
                    if (file.kind == tv.own.owntv.core.files.LocalFileKind.AUDIO) playerMode = PlayerMode.AUDIO_HUD
                },
                onPlayWebdav = { server, listing, entries, file, position, profile ->
                    scope.launch {
                        fileCategories.whenAllowed(gate, entries, file) { queue ->
                            val headers = remoteFiles.webdavHeaders(server)
                            openFullscreen(MainSection.FILES)
                            liveVm.stopPreview()
                            player.playLocalFiles(context, listing, queue, file, position, profile, headers) { subtitle ->
                                remoteFiles.webdavSidecar(server, subtitle, java.io.File(context.cacheDir, "webdav_subtitles"))
                            }
                            if (file.kind == tv.own.owntv.core.files.LocalFileKind.AUDIO) {
                                player.enterAudioOnly()
                                playerMode = PlayerMode.AUDIO_HUD
                            }
                        }
                    }
                },
                onAddPlaylist = { openSourceAdd = true; onSelectSection(MainSection.SETTINGS) },
                onPlay = { listing, entries, file, position, profile ->
                    scope.launch {
                        fileCategories.whenAllowed(gate, entries, file) { queue ->
                            filesLastPlayed = file.location
                            openFullscreen(MainSection.FILES)
                            liveVm.stopPreview()
                            player.playLocalFiles(context, listing, queue, file, position, profile)
                            if (file.kind == tv.own.owntv.core.files.LocalFileKind.AUDIO) {
                                player.enterAudioOnly()
                                playerMode = PlayerMode.AUDIO_HUD
                            }
                        }
                    }
                },
            )

            selectedSection == MainSection.SPORTS -> tv.own.owntv.features.sports.SportsScreen(
                onPlayChannel = { ch, zap -> scope.launch { if (liveVm.ensurePlayingByIdAsync(ch.id, zap)) openFullscreen(MainSection.LIVE_TV) } },
                onAddPlaylist = { onSelectSection(MainSection.SETTINGS) },
                onChildFocused = { onContentFocused() },
                onEntryHook = { sportsEntry = it },
                active = playerMode == PlayerMode.NONE,
                contentStart = contentStart,
                modifier = Modifier.fillMaxSize(),
            )

            selectedSection == MainSection.EPG -> EpgScreen(
                onFullscreen = { openFullscreen() },
                onPlayChannel = guidePlayChannel,
                onPlayCatchup = guidePlayCatchup,
                previewEnabled = playerMode == PlayerMode.NONE,
                onEntryHook = { guideEntry = it },
                onAddEpg = { openEpgAdd = true; onSelectSection(MainSection.SETTINGS) },
                restoreFocus = restoreFocus,
                onRestored = { restoreFocus = false },
                modifier = Modifier
                    .fillMaxSize()
                    .onFocusChanged { if (it.hasFocus) onContentFocused() }
                    .focusGroup(),
            )
        }
}

/** Runs [play] when the category lock and the profile allow [file], with those of [entries] they allow too: a download or a recording keeps its category in Files. */
private suspend fun tv.own.owntv.core.categorylock.FileCategories.whenAllowed(
    gate: tv.own.owntv.core.categorylock.PlaybackGate,
    entries: List<tv.own.owntv.core.files.LocalFile>,
    file: tv.own.owntv.core.files.LocalFile,
    play: suspend (queue: List<tv.own.owntv.core.files.LocalFile>) -> Unit,
) {
    val categories = ofPaths(entries.map { it.location } + file.location)
    gate.run(categories[file.location] ?: tv.own.owntv.core.customize.ItemCategory.Found(null)) {
        play(entries.filter { e -> categories[e.location]?.let { gate.allows(it) } != false })
    }
}
