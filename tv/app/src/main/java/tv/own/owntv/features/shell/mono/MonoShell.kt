package tv.own.owntv.features.shell.mono

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.weather.WeatherInfo
import tv.own.owntv.features.more.PlaylistSwitch
import tv.own.owntv.features.more.TopTabsMore
import tv.own.owntv.features.shell.LibraryPage
import tv.own.owntv.features.shell.LocalShellTop
import tv.own.owntv.features.shell.OfflineBanner
import tv.own.owntv.features.shell.host.PlayerMode
import tv.own.owntv.features.shell.ShellContent
import tv.own.owntv.features.shell.ShellContentEffects
import tv.own.owntv.features.shell.ShellDetailsHost
import tv.own.owntv.features.shell.components.SolidAmbientBackdrop
import tv.own.owntv.features.shell.isDetachedDetails
import tv.own.owntv.features.shell.host.BackAction
import tv.own.owntv.features.shell.host.ShellHostScope
import tv.own.owntv.features.shell.host.ShellNavigationHooks
import tv.own.owntv.features.shell.host.shouldShowBrowseContent
import tv.own.owntv.features.shell.rememberShellContentState
import tv.own.owntv.ui.components.mono.HeroPageState
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.LocalGlass

/** Frames a screen gets to offer somewhere to focus before Down gives up on its entry hook. */
private const val ENTRY_FRAMES = 8

/** How long a screen gets to take focus after the player changed, before focus is parked in the content. */
private const val LOST_FOCUS_MS = 700L

/** How long focus stays parked before the screen's first item takes it, when the screen asked for none. */
private const val PARKED_MS = 1_500L

/** Who has focus, as far as the bar's rules need to know. */
private class MonoFocus {
    /**
     * True while the user is on the bar (or Library's pills) by intent: the screens may not take focus
     * then, however late they load. Down, the icons and whatever opens a screen by itself let go.
     */
    var held = false
    var bar = false
    var pills = false

    /** Focus was last held on a Library pill, not on the bar. */
    var onPills = false
    var browse = false

    /** Up is down on the remote, so a focus move now is the user's way to the bar. */
    var movingUp = false

    fun barOpen(): Boolean = barMayTakeFocus(bar, held, movingUp)
}

/**
 * The top-tab shell: [TabBar] over the same screens the dock shell shows, under the same overlay host.
 * MainSection stays the only navigation state.
 */
@Composable
internal fun MonoShell(
    host: ShellHostScope,
    selectedSection: MainSection,
    visibleSections: Set<MainSection>,
    onSelectSection: (MainSection) -> Unit,
    uiZoomPercent: Int,
    onSetZoom: (Int) -> Unit,
    fontCustomization: tv.own.owntv.core.theme.FontCustomization,
    onSetFontCustomization: (tv.own.owntv.core.theme.FontCustomization) -> Unit,
    avatarId: Int,
    avatarPath: String,
    profileName: String,
    playlists: List<SourceEntity>,
    activePlaylistId: Long,
    weatherInfo: WeatherInfo?,
    weatherFahrenheit: Boolean,
    activeProfileId: Long?,
    isOffline: Boolean,
    onSwitchProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val content = rememberShellContentState(host, onSelectSection)
    val shellVm = content.shellVm
    val playerMode by shellVm.playerMode
    val openedMovie by content.movieVm.openedMovie.collectAsStateWithLifecycle()
    val openedSeries by content.seriesVm.openedSeries.collectAsStateWithLifecycle()
    val detailsFullBleed = isDetailsFullBleed(openedMovie != null, openedSeries != null)
    ShellContentEffects(content, selectedSection, activeProfileId, activePlaylistId, detailsOpen = detailsFullBleed, preloadGuide = false)

    val settingsRepo = koinInject<tv.own.owntv.core.settings.SettingsRepository>()
    val audioBackKeepsPlaying by settingsRepo.audioBackKeepsPlaying.collectAsStateWithLifecycle(initialValue = true)
    val ambientGlowEnabled by settingsRepo.ambientGlowEnabled.collectAsStateWithLifecycle(initialValue = false)
    val ambientGlowPulse by settingsRepo.ambientGlowPulse.collectAsStateWithLifecycle(initialValue = true)
    val animationLevel by settingsRepo.animationLevel.collectAsStateWithLifecycle(initialValue = tv.own.owntv.core.theme.AnimationLevel.FULL)

    val focus = remember { MonoFocus() }
    val heroState = remember { HeroPageState() }
    val selectedTab = heroState.selectedTab
    val screen = remember { FocusRequester() }
    val libraryPill = remember { FocusRequester() }
    // Where focus waits, unseen, while the screen has nothing to take it.
    val park = remember { FocusRequester() }
    var parked by remember { mutableStateOf(false) }
    var entryJob by remember { mutableStateOf<Job?>(null) }

    // Where Back from Search or More returns to.
    var lastSection by remember { mutableStateOf(MainSection.HOME) }
    val tabs = monoTabs(visibleSections)
    val tab = monoTabOf(selectedSection)
    val selectedIndex = tabs.indexOf(tab)
    val extraPage by shellVm.libraryPage.collectAsStateWithLifecycle()
    val libraryPage = currentLibraryPage(selectedSection, extraPage)
    val libraryPills = if (tab == MonoTab.LIBRARY) libraryPages(visibleSections) else emptyList()
    val detachedDetails = isDetachedDetails(selectedSection, extraPage, openedMovie != null, openedSeries != null)
    LaunchedEffect(selectedSection, detailsFullBleed) {
        if (shouldUpdateLastSection(tab, detailsFullBleed)) lastSection = selectedSection
    }
    // Another page: a key held on the last one no longer counts.
    LaunchedEffect(selectedSection, extraPage, openedMovie?.id, openedSeries?.id, playerMode) { tv.own.owntv.features.vod.mono.HeldKey.reset() }
    LaunchedEffect(detailsFullBleed) {
        if (detailsFullBleed) focus.held = false
    }
    // Favourites' filter, History's tab and their scroll places, across the player.
    val pageState = rememberSaveableStateHolder()

    val focusBar: () -> Unit = {
        entryJob?.cancel()
        focus.held = true
        focus.onPills = false
        runCatching { selectedTab.requestFocus() }
    }
    // Chooses a place from the bar or a pill, which keeps focus. Leaving Search's trending result forgets it.
    val chooseFromBar: (() -> Unit) -> Unit = { choose ->
        if (content.trendingSearchActive) {
            content.searchVm.setQuery("")
            content.trendingSearchActive = false
            content.restoreTrendingSearchFocus = false
        }
        entryJob?.cancel()
        focus.held = true
        host.restoreFocus = false
        content.closeAllDetails()
        choose()
    }
    val selectFromBar: (MainSection) -> Unit = { section -> chooseFromBar { onSelectSection(section) } }
    val selectTab: (MonoTab) -> Unit = { chosen ->
        if (chosen == MonoTab.LIBRARY) {
            chooseFromBar { shellVm.openLibrary(libraryPageFor(shellVm.lastLibraryPage, visibleSections)) }
        } else {
            selectFromBar(sectionForTab(chosen, visibleSections))
        }
    }
    // For Back, which changes the section first: the tab to land on is composed a frame later.
    val selectAndFocusBar: (MainSection) -> Unit = { section ->
        focus.onPills = false
        // A Library section stands for the tab: its page may be Favourites or History.
        if (monoTabOf(section) == MonoTab.LIBRARY) selectTab(MonoTab.LIBRARY) else selectFromBar(section)
        entryJob = scope.launch {
            withFrameNanos { }
            runCatching { selectedTab.requestFocus() }
        }
    }
    val enterScreen: () -> Unit = {
        entryJob?.cancel()
        focus.held = false
        entryJob = scope.launch {
            // Two frames: a section chosen just now has to compose and register its own hook.
            withFrameNanos { }
            repeat(ENTRY_FRAMES) {
                withFrameNanos { }
                val hook = content.entryFor(shellVm.selectedSection.value)
                val entered = hook?.invoke() ?: runCatching { screen.requestFocus() }.getOrDefault(false)
                if (entered) return@launch
            }
            // Nothing to focus through the screen's own way in (an empty list, say).
            if (!runCatching { libraryPill.requestFocus() }.getOrDefault(false)) runCatching { screen.requestFocus() }
        }
    }

    // Down from the Library tab lands on the open page's pill, one more Down in the page.
    val enterPills: () -> Unit = {
        entryJob?.cancel()
        focus.held = true
        focus.onPills = true
        entryJob = scope.launch {
            // A tab chosen just now has to compose its pills.
            withFrameNanos { }
            runCatching { libraryPill.requestFocus() }
        }
    }

    // The screen's own way in, or its first item. False when it has nothing to focus yet.
    val tryEnter: () -> Boolean = {
        content.entryFor(shellVm.selectedSection.value)?.invoke() == true ||
            runCatching { screen.requestFocus() }.getOrDefault(false)
    }
    LaunchedEffect(parked) {
        if (!parked) return@LaunchedEffect
        // The user was on the bar (a dialog over it closed, say): back there.
        if (focus.held) {
            withFrameNanos { }
            if (focus.onPills) enterPills() else focusBar()
        } else {
            delay(PARKED_MS)
            tryEnter()
        }
    }

    BackHandler(enabled = !host.isHostOverlayActive) {
        val back = resolveMonoBack(
            playerMode, audioBackKeepsPlaying, host.showAvatarPicker, host.showPlaylistPicker, host.showExit,
            selectedSection, content.searchReturn, barFocused = focus.bar,
        )
        when (back) {
            MonoBack.ForYou -> selectAndFocusBar(MainSection.HOME)
            MonoBack.LastTab -> selectAndFocusBar(lastSection.takeIf { monoTabOf(it) in tabs } ?: MainSection.HOME)
            is MonoBack.Shared -> when (back.action) {
                BackAction.SETTINGS_TO_MORE -> {
                    focus.held = false
                    host.restoreFocus = true
                    onSelectSection(MainSection.MORE)
                }
                BackAction.RETURN_TO_SEARCH -> {
                    focus.held = false
                    content.returnToSearch()
                }
                BackAction.OPEN_EXIT_DIALOG -> host.openExitDialog()
                BackAction.FOCUS_CHROME -> focusBar()
                // The host's.
                else -> Unit
            }
        }
    }

    // The host's root key handlers and remote shortcuts reach the shell's navigation through these.
    val latestHooks by rememberUpdatedState(
        ShellNavigationHooks(
            // Coming back from the player, the screen puts focus on what was played.
            onFocusChrome = { if (!host.restoreFocus) focusBar() },
            onChromeKey = {},
            onShortcutSection = { section ->
                focus.held = false
                host.restoreFocus = false
                content.onShortcutSection(section)
            },
        ),
    )
    DisposableEffect(host) {
        val unregister = host.registerNavigationHooks { latestHooks }
        onDispose { unregister() }
    }
    LaunchedEffect(Unit) {
        tv.own.owntv.core.util.Perf.stamp("shell-composed")
        withFrameNanos { }
        // Settings may be opening with a request of its own (setup's "Add a TV guide").
        if (selectedSection != MainSection.SETTINGS && !content.openEpgAdd && !detailsFullBleed) focusBar()
    }
    LaunchedEffect(playerMode) {
        if (!shouldShowBrowseContent(playerMode)) {
            // Coming back from a full-screen player, the screen takes focus, wherever it was opened from.
            focus.held = false
            return@LaunchedEffect
        }
        delay(LOST_FOCUS_MS)
        if (!focus.browse && !parked) runCatching { park.requestFocus() }
    }

    val shellBase = if (LocalGlass.current.enabled) Color.Transparent else MonoThemeTokens.colors.background

    Box(
        modifier
            .fillMaxSize()
            .background(shellBase)
            .onPreviewKeyEvent { e ->
                focus.movingUp = e.key == Key.DirectionUp && e.type == KeyEventType.KeyDown
                false
            },
    ) {
        // Hidden while the player is fullscreen; it stays behind the docked mini-player.
        if (shouldShowBrowseContent(playerMode)) {
            // Above everything, so it is what Android finds first when the focused item disappears. It
            // shows nothing and passes Up to the bar; the other keys only ask the screen to take focus.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .focusProperties { canFocus = !focus.movingUp && !focus.bar }
                    .focusRequester(park)
                    .onFocusChanged { parked = it.isFocused }
                    .onKeyEvent { e ->
                        val move = e.key == Key.DirectionDown || e.key == Key.DirectionLeft || e.key == Key.DirectionRight
                        val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                        if (e.key != Key.DirectionUp && !move && !ok) return@onKeyEvent false
                        if (e.type == KeyEventType.KeyDown) {
                            if (e.key == Key.DirectionUp) focusBar() else if (move) tryEnter()
                        }
                        true
                    }
                    .focusable(),
            )
            val spacing = MonoThemeTokens.spacing
            Column(
                Modifier
                    .fillMaxSize()
                    .background(MonoThemeTokens.colors.background)
                    .onFocusChanged { focus.browse = it.hasFocus }
                    // One group with a restorer: coming back from the mini player lands on the control left.
                    .focusRequester(host.shellContentFocus)
                    .focusRestorer()
                    .focusGroup(),
            ) {
                if (isOffline) OfflineBanner()
                val extra = extraPage
                val isMonoLive = (selectedSection == MainSection.LIVE_TV || selectedSection == MainSection.EPG) && extra == null
                val isMonoBrowse = (selectedSection == MainSection.MOVIES || selectedSection == MainSection.SERIES) && extra == null
                val barInsideScreen = (selectedSection == MainSection.HOME && extra == null) || isMonoLive || isMonoBrowse
                val hideTopBar = barInsideScreen || detailsFullBleed
                val topBarContent: @Composable () -> Unit = {
                    MonoTopBar(
                        tabs = tabs,
                        selectedIndex = selectedIndex,
                        selectedSection = selectedSection,
                        weatherInfo = weatherInfo,
                        weatherFahrenheit = weatherFahrenheit,
                        selectedTab = selectedTab,
                        focusable = focus::barOpen,
                        onSelectTab = selectTab,
                        onSearch = {
                            focus.held = false
                            host.restoreFocus = false
                            content.searchVm.setQuery("")
                            content.trendingSearchActive = false
                            content.restoreTrendingSearchFocus = false
                            content.searchTakesFocus = true
                            if (selectedSection == MainSection.SEARCH) enterScreen() else onSelectSection(MainSection.SEARCH)
                        },
                        onProfile = {
                            host.restoreFocus = false
                            onSelectSection(MainSection.MORE)
                            enterScreen()
                        },
                        onDown = { fromIcon ->
                            if (fromIcon && (playerMode == PlayerMode.AUDIO || playerMode == PlayerMode.MINI)) {
                                focus.held = false
                                host.enterNowPlaying()
                            } else if (!fromIcon && monoTabOf(shellVm.selectedSection.value) == MonoTab.LIBRARY) {
                                enterPills()
                            } else {
                                enterScreen()
                            }
                        },
                        onBarFocusChanged = { focus.bar = it },
                        onBarHorizontalKey = {
                            entryJob?.cancel()
                            focus.held = true
                        },
                    )
                }
                if (!hideTopBar) {
                    Box(Modifier.padding(top = spacing.tvSafeVertical, bottom = spacing.sm)) { topBarContent() }
                }
                host.audioBarContent?.let { audioBar ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = spacing.tvSafeHorizontal),
                        horizontalArrangement = Arrangement.End,
                    ) { audioBar() }
                }
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        // Left and Right stop at the screen's edge; a wider search would jump to the bar.
                        .focusProperties {
                            onExit = {
                                if (requestedFocusDirection == FocusDirection.Left ||
                                    requestedFocusDirection == FocusDirection.Right ||
                                    (detailsFullBleed && requestedFocusDirection == FocusDirection.Up && host.audioBarContent == null)
                                ) {
                                    cancelFocusChange()
                                }
                            }
                        }
                        .focusGroup(),
                ) {
                    if (!detailsFullBleed && libraryPills.isNotEmpty()) {
                        Row(
                            Modifier
                                .padding(horizontal = spacing.tvSafeHorizontal, vertical = spacing.sm)
                                .onFocusChanged {
                                    focus.pills = it.hasFocus
                                    if (it.hasFocus) {
                                        focus.held = true
                                        focus.onPills = true
                                    }
                                }
                                // Down goes into the page, Up to the tab.
                                .onPreviewKeyEvent { e ->
                                    if (e.key != Key.DirectionDown && e.key != Key.DirectionUp) return@onPreviewKeyEvent false
                                    if (e.type == KeyEventType.KeyDown) {
                                        if (e.key == Key.DirectionDown) enterScreen() else focusBar()
                                    }
                                    true
                                }
                                // Up from the page lands on the open page's pill.
                                .focusProperties { onEnter = { runCatching { libraryPill.requestFocus() } } }
                                .focusGroup(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            libraryPills.forEach { page ->
                                val chosen = page == libraryPage
                                PillButton(
                                    text = stringResource(page.label),
                                    onClick = {
                                        if (!chosen) {
                                            chooseFromBar { shellVm.openLibrary(page) }
                                            focus.onPills = true
                                        }
                                    },
                                    primary = chosen,
                                    modifier = if (chosen) Modifier.focusRequester(libraryPill) else Modifier,
                                )
                            }
                        }
                    }
                    // Two groups: the guard and the restorer each need a focus target of their own.
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .focusProperties {
                                onEnter = { if (!hideTopBar && focus.held && (focus.bar || focus.pills)) cancelFocusChange() }
                            }
                            .focusGroup(),
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                // Should a screen get focus past the guard, the bar takes it back. Every
                                // way in that the user asked for has let go of the bar first.
                                .onFocusChanged {
                                    if (!hideTopBar && it.hasFocus && focus.held) {
                                        scope.launch {
                                            withFrameNanos { }
                                            if (focus.held) {
                                                runCatching { (if (focus.onPills) libraryPill else selectedTab).requestFocus() }
                                            }
                                        }
                                    }
                                }
                                .focusRequester(screen)
                                .focusRestorer()
                                .focusGroup(),
                        ) {
                            // Full-bleed screens (For You hero and detached details) start at y = 0.
                            CompositionLocalProvider(LocalShellTop provides if (hideTopBar) 0.dp else spacing.sm) {
                                when {
                                    detachedDetails || detailsFullBleed -> ShellDetailsHost(
                                        state = content,
                                        selectedSection = selectedSection,
                                        openedMovie = openedMovie,
                                        openedSeries = openedSeries,
                                        onChildFocused = {},
                                        modifier = Modifier.fillMaxSize(),
                                        monoSeries = true,
                                    )
                                    extra != null -> pageState.SaveableStateProvider(extra.name) {
                                        LibraryExtraPage(content, extra, spacing.tvSafeHorizontal)
                                    }
                                    else -> ShellContent(
                                        state = content,
                                        selectedSection = selectedSection,
                                        contentStart = spacing.tvSafeHorizontal,
                                        onContentFocused = {},
                                        uiZoomPercent = uiZoomPercent,
                                        onSetZoom = onSetZoom,
                                        fontCustomization = fontCustomization,
                                        onSetFontCustomization = onSetFontCustomization,
                                        profileName = profileName,
                                        avatarId = avatarId,
                                        avatarPath = avatarPath,
                                        onSwitchProfile = onSwitchProfile,
                                        topTabsMore = TopTabsMore(
                                            playlist = if (playlists.size > 1) {
                                                PlaylistSwitch(host::openPlaylistPicker, host::updatePlaylistPillBounds)
                                            } else {
                                                null
                                            },
                                        ),
                                        monoHome = if (selectedSection == MainSection.HOME) {
                                            MonoHomeHost(
                                                heroState = heroState,
                                                topBar = topBarContent,
                                                onFocusBar = { selectAndFocusBar(MainSection.HOME) },
                                                activeProfileId = activeProfileId,
                                                activePlaylistId = activePlaylistId,
                                                continueActions = content.continueActions,
                                            )
                                        } else {
                                            null
                                        },
                                        monoLive = if (isMonoLive) {
                                            tv.own.owntv.features.live.mono.MonoLiveHost(
                                                topBar = topBarContent,
                                                onFocusBar = focusBar,
                                                hasMultiplePlaylists = playlists.size > 1,
                                                onOpenPlaylistPicker = host::openPlaylistPicker,
                                                isOffline = isOffline,
                                                onAddPlaylist = {
                                                    content.openSourceAdd = true
                                                    onSelectSection(MainSection.SETTINGS)
                                                },
                                                onAddEpg = {
                                                    content.openEpgAdd = true
                                                    onSelectSection(MainSection.SETTINGS)
                                                },
                                                guideAsked = selectedSection == MainSection.EPG,
                                                onGuideClosed = {
                                                    if (selectedSection == MainSection.EPG && MainSection.LIVE_TV in visibleSections) onSelectSection(MainSection.LIVE_TV)
                                                },
                                            )
                                        } else {
                                            null
                                        },
                                        monoBrowse = if (isMonoBrowse) {
                                            tv.own.owntv.features.vod.mono.MonoBrowseHost(
                                                heroState = heroState,
                                                topBar = topBarContent,
                                                onFocusBar = focusBar,
                                                detailsFullBleed = detailsFullBleed,
                                                trailerAllowed = playerMode == PlayerMode.NONE && !detailsFullBleed,
                                                activeProfileId = activeProfileId,
                                                activePlaylistId = activePlaylistId,
                                                continueActions = content.continueActions,
                                            )
                                        } else {
                                            null
                                        },
                                        openedMovie = openedMovie,
                                        openedSeries = openedSeries,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            SolidAmbientBackdrop(
                glowEnabled = ambientGlowEnabled,
                pulseEnabled = ambientGlowPulse && animationLevel != tv.own.owntv.core.theme.AnimationLevel.OFF,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** A Library page's name. */
private val LibraryPage.label: Int
    get() = when (this) {
        LibraryPage.FAVOURITES -> R.string.content_category_favorites
        LibraryPage.HISTORY -> R.string.content_category_history
        LibraryPage.DOWNLOADS -> MainSection.DOWNLOADS.labelRes
        LibraryPage.FILES -> MainSection.FILES.labelRes
    }
