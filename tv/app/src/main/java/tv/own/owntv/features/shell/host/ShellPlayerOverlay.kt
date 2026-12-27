package tv.own.owntv.features.shell.host

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.categorylock.rememberDueReminder
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.shell.ShellViewModel
import tv.own.owntv.player.MiniPlayer
import tv.own.owntv.player.PlaybackEngine
import tv.own.owntv.player.PlayerHud
import tv.own.owntv.player.PlayerVideoSurface
import tv.own.owntv.player.alignment
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.components.keepsToastBelow

/**
 * The player surface with everything drawn on it: the HUD and its overlays when full screen, the mini
 * player when docked. Always composed, so the flows it reads live as long as the shell does; the
 * surface itself is one call site, so docking and expanding never recreate it.
 */
@Composable
internal fun BoxScope.ShellPlayerOverlay(
    state: ShellOverlayState,
    activeProfileId: Long?,
    onSelectSection: (MainSection) -> Unit,
) {
    val playback = state.playback
    val scope = rememberCoroutineScope()
    val subtitleLoadFailed = stringResource(R.string.content_subtitle_load_failed)
    val shellVm = koinViewModel<ShellViewModel>()
    val playerMode by shellVm.playerMode
    val zapSource by shellVm.zapSource
    val liveVm = koinViewModel<LiveViewModel>()
    val epgVm = koinViewModel<tv.own.owntv.features.epg.EpgViewModel>()
    val movieVm = koinViewModel<MovieViewModel>()
    val seriesVm = koinViewModel<SeriesViewModel>()
    val player = state.player
    val channelVersions = koinInject<tv.own.owntv.core.live.ChannelVersions>()
    val settingsRepo = koinInject<tv.own.owntv.core.settings.SettingsRepository>()
    val miniSizePct by settingsRepo.miniPlayerSizePct.collectAsStateWithLifecycle(initialValue = tv.own.owntv.core.player.MiniPlayerSize.DEFAULT)
    val miniPosName by settingsRepo.miniPlayerPosition.collectAsStateWithLifecycle(initialValue = tv.own.owntv.core.player.MiniPlayerPosition.DEFAULT.name)
    val miniPos = tv.own.owntv.core.player.MiniPlayerPosition.fromName(miniPosName)
    val subtitleController = koinInject<tv.own.owntv.core.subtitles.SubtitleController>()
    val subtitleContext by subtitleController.current.collectAsStateWithLifecycle()
    val subtitleFolder by settingsRepo.subtitleFolder.collectAsStateWithLifecycle(null)
    var showSubtitleSearch by state::showSubtitleSearch
    var showLocalSubPicker by state::showLocalSubPicker
    var showFolderSubs by state::showFolderSubs
    var showSubFolderPicker by state::showSubFolderPicker
    var showChannelList by state::showChannelList
    var showHistoryList by state::showHistoryList
    var liveHudVisible by remember { mutableStateOf(false) }
    val liveCanZap by liveVm.canZap.collectAsStateWithLifecycle()
    // Full-screen is running on the ExoPlayer engine (a promoted Live preview) rather than mpv.
    val liveOnExo by liveVm.liveOnExo.collectAsStateWithLifecycle()
    val openingChannel by liveVm.openingChannel.collectAsStateWithLifecycle()
    // Whichever engine is on the speaker right now.
    val activeEngine: PlaybackEngine = if (liveOnExo) liveVm.previewEngine else player
    // Leaving the app while video plays can keep it going in a picture-in-picture window, which shows
    // the video alone. Coming back from the window always lands on full screen.
    val (inPip, pipSource) = tv.own.owntv.features.pip.rememberShellPictureInPicture(
        playerShown = playerMode == PlayerMode.FULLSCREEN || playerMode == PlayerMode.MINI,
        multiview = state.multiview != null,
        engine = activeEngine,
        videoAspect = activeEngine.videoAspect,
        onReturnToApp = { if (playerMode == PlayerMode.MINI) playback.expandPlayer() },
    )
    val previousLiveChannel by liveVm.previousChannelTarget.collectAsStateWithLifecycle()
    // A catch-up archive programme is playing (Guide "Watch from start" or the Live TV catch-up picker)
    // rather than the live stream — the HUD swaps live-only controls for the VOD ones.
    val catchupActive by liveVm.catchupActive.collectAsStateWithLifecycle()
    val vodAlternateActive by player.alternateBackendActive.collectAsStateWithLifecycle()
    // Auto frame rate: only ever applied to the FULL-SCREEN surface (never the mini-player or the
    // in-pane Live preview) — see FrameRateController.
    val autoFrameRateFilms by settingsRepo.autoFrameRateFilms.collectAsStateWithLifecycle(initialValue = false)
    val autoFrameRateLive by settingsRepo.autoFrameRateLive.collectAsStateWithLifecycle(initialValue = false)
    val afrMatchResolution by settingsRepo.afrMatchResolution.collectAsStateWithLifecycle(initialValue = false)
    val afrPauseSecs by settingsRepo.afrPauseSecs.collectAsStateWithLifecycle(initialValue = 0)
    // ...and the one-time suggestion to turn it on, for the 25-fps-on-60-Hz judder the direct render path
    // cannot fix by itself. `true` until the flag is read, so it can never flash on first frame.
    val afrPrompted by settingsRepo.autoFrameRatePrompted.collectAsStateWithLifecycle(initialValue = true)
    // Direct tune (type a channel number on the remote). Settings › Live TV › Channel numbers; default on.
    val directTuneEnabled by settingsRepo.directTune.collectAsStateWithLifecycle(initialValue = true)
    val playerRemoteOptions by settingsRepo.playerRemoteOptions.collectAsStateWithLifecycle(initialValue = tv.own.owntv.core.settings.PlayerRemoteOptions())
    // Live rewind / timeshift: whether the live channel supports catch-up, and how far behind live we are.
    val canRewindLive by liveVm.canRewindLive.collectAsStateWithLifecycle()
    // The offset itself ticks once a second while an archive plays. Held as State and deliberately NOT
    // read here — reading it in the shell's own scope invalidated the whole shell body every second.
    // It is handed to the HUD as a lambda, so only the HUD reads the ticking value; the shell needs
    // just the on/off fact, which changes when the user enters or leaves the rewind and no oftener.
    val timeshiftOffsetState = liveVm.timeshiftOffsetSec.collectAsStateWithLifecycle()
    val watchingWallState = liveVm.watchingWallMs.collectAsStateWithLifecycle()
    val onLocalCopy by liveVm.onLocalCopy.collectAsStateWithLifecycle()
    val timeshifted by remember(liveVm) {
        liveVm.timeshiftOffsetSec.map { it != null }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(false)
    // The multi-day guide for the rewind timeline is read only while it can be shown (the same test
    // the HUD applies below); otherwise its query would re-run on every channel-list focus step.
    val wantTimeline = playerMode == PlayerMode.FULLSCREEN && zapSource == MainSection.LIVE_TV && !catchupActive && canRewindLive
    val timelineProgrammes by remember(liveVm, wantTimeline) {
        if (wantTimeline) liveVm.timelineProgrammes else flowOf(emptyList())
    }.collectAsStateWithLifecycle(emptyList())
    val zapChannels by liveVm.zapChannels.collectAsStateWithLifecycle()
    val zapListTitle by liveVm.zapListTitle.collectAsStateWithLifecycle()
    val zapListKey by liveVm.zapListKey.collectAsStateWithLifecycle()
    // Favorites and History have no provider name to show — their labels are UI strings, so the overlay
    // used to head both of them "All channels".
    val builtInListTitle = builtInListTitles()
    val showCategoryBrowser by liveVm.showCategoryBrowser.collectAsStateWithLifecycle()
    val browserRailItems = liveVm.railItems.collectAsStateWithLifecycle().value.let { all -> remember(all) { all.filterNot { it.sealed } } }
    val zapOverlayTitle = browserRailItems.titleOf(zapListKey) ?: CategoryLabel(zapListTitle ?: builtInListTitle(zapListKey))
    // The channel browser's right-hand list (◀◀ in the player) and its heading.
    val peekChannels by liveVm.peekChannels.collectAsStateWithLifecycle()
    val peekKey by liveVm.peekKey.collectAsStateWithLifecycle()
    val peekTitle = browserRailItems.titleOf(peekKey)
        ?: if (peekChannels == zapChannels) zapOverlayTitle else CategoryLabel(builtInListTitle(peekKey))
    val browserRailCounts by liveVm.railCounts.collectAsStateWithLifecycle()
    val previewChannel by liveVm.previewChannel.collectAsStateWithLifecycle()
    val playerRecording by liveVm.playerRecording.collectAsStateWithLifecycle()
    val overlayProgrammes by liveVm.nowProgrammes.collectAsStateWithLifecycle()
    val overlayFavoriteIds by liveVm.favoriteIds.collectAsStateWithLifecycle()
    val overlayPlaylistMarks by liveVm.playlistMarks.collectAsStateWithLifecycle()
    // Favorite state for the player HUD's in-stream favorite toggle (live channel / movie / series).
    val liveFavoriteIds by liveVm.favoriteIds.collectAsStateWithLifecycle()
    val multiviewEnabled by settingsRepo.multiviewEnabled.collectAsStateWithLifecycle(false)
    val recordWatchingEnabled by settingsRepo.recordWhatImWatching.collectAsStateWithLifecycle(false)
    val liveLeftRightRewinds by settingsRepo.liveLeftRightRewinds.collectAsStateWithLifecycle(false)
    val favorite = playingFavorite(zapSource, liveVm, movieVm, seriesVm)
    // Current programme per channel for the in-player channel list overlay (small subtitle under each row).
    // Only resolved while the overlay is actually open. Keyed on the channel set so a zap-list change re-resolves.
    // Shares the Live list's resolved titles, so opening the overlay over a list already on screen
    // asks for nothing, and only genuinely new channels cost a query.
    val overlayNowPlaying by liveVm.nowPlaying.collectAsStateWithLifecycle()
    LaunchedEffect(showChannelList, liveHudVisible, zapChannels) {
        if ((showChannelList || liveHudVisible) && zapChannels.size > 1) liveVm.ensureNowPlaying(zapChannels)
    }
    LaunchedEffect(showChannelList, showCategoryBrowser, peekChannels) {
        if (showChannelList && showCategoryBrowser && peekChannels.isNotEmpty()) liveVm.ensureNowPlaying(peekChannels)
    }
    // Recently-watched channels for the right-hand history overlay — re-read each time it opens (and
    // after a zap, since tuning writes a new history row) so the newest channel is always on top.
    val historyEntries by produceState(emptyList<tv.own.owntv.core.database.dao.ChannelWithWatchedAt>(), showHistoryList, previewChannel?.id) {
        if (!showHistoryList) { value = emptyList(); return@produceState }
        value = runCatching { liveVm.historyChannels() }.getOrDefault(emptyList())
    }
    val historyChannels = remember(historyEntries) { historyEntries.map { it.channel } }
    val historyWatchedAt = remember(historyEntries) { historyEntries.associate { it.channel.id to it.watchedAt } }
    val historyNowPlaying = overlayNowPlaying // one shared map; the history rail adds to it below
    LaunchedEffect(historyChannels) { liveVm.ensureNowPlaying(historyChannels) }
      if (state.multiview == null && (playerMode == PlayerMode.FULLSCREEN || playerMode == PlayerMode.MINI)) {
        val isFull = playerMode == PlayerMode.FULLSCREEN
        Box(
            modifier = (if (isFull || inPip) {
                Modifier.fillMaxSize().background(Color.Black)
            } else {
                // Dynamic docked size/position: a screen-width fraction at the chosen corner/edge, so it
                // scales with the panel + UI zoom (never a fixed-size box).
                Modifier.align(miniPos.alignment).padding(24.dp)
                    .fillMaxWidth(tv.own.owntv.core.player.MiniPlayerSize.fraction(miniSizePct)).aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(14.dp)).background(Color.Black)
            }).then(pipSource),
        ) {
            // Single unified video surface: renders whichever PlaybackEngine owns playback in BOTH
            // full-screen AND the docked mini-player (same call site = the surface persists across dock/
            // expand, so playback never blips). Subtitle overlays are mounted inside PlayerVideoSurface
            // strictly when SubtitleOutput is non-None (keeping 4K direct scan-out intact).
            PlayerVideoSurface(
                engine = activeEngine,
                modifier = Modifier.fillMaxSize(),
                keepAwake = liveOnExo,
                autoFrameRateFilms = isFull && !inPip && autoFrameRateFilms,
                autoFrameRateLive = isFull && !inPip && autoFrameRateLive,
                afrMatchResolution = afrMatchResolution,
                afrHoldSecs = afrPauseSecs,
                showSubtitles = !inPip,
                // Tied to the chosen mini size, but nudged up and floored: a strictly proportional
                // line would be unreadable in the smallest box.
                subtitleSizeScale = if (isFull) 1f else {
                    (tv.own.owntv.core.player.MiniPlayerSize.fraction(miniSizePct) * 1.5f).coerceIn(0.35f, 0.7f)
                },
            )
            // The item has no video track of its own (a radio channel, a music-only "movie"). Playing it is
            // correct — but a black screen with sound reads as a broken player, so name what is happening.
            // Read from whichever engine is on screen; only ever composed when there is no video to lose.
            val audioOnlyMedia by activeEngine.audioOnlyMedia.collectAsStateWithLifecycle()
            if (audioOnlyMedia && !inPip) {
                tv.own.owntv.player.AudioOnlyBadge(modifier = Modifier.fillMaxSize(), compact = !isFull)
            }
            // The switch for what is on screen: Live TV's for a channel, films and series' otherwise.
            val afrLive = activeEngine.isLiveContent
            val autoFrameRate = if (afrLive) autoFrameRateLive else autoFrameRateFilms
            if (isFull && !inPip && !autoFrameRate && !afrPrompted) {
                // Frame rate of whichever engine is on screen. On the mpv side this is what the direct
                // path judders on; on Exo it now survives "Measured stream stats" being off.
                val activeFps by activeEngine.videoFps.collectAsStateWithLifecycle()
                tv.own.owntv.player.AutoFrameRatePrompt(
                    fps = activeFps,
                    afrEnabled = autoFrameRate,
                    alreadyPrompted = afrPrompted,
                    // Mark it answered on BOTH paths. Enabling only set the setting, so a user who later
                    // turned Auto frame rate back off was offered the "once ever" suggestion all over again.
                    onEnable = {
                        scope.launch {
                            if (afrLive) settingsRepo.setAutoFrameRateLive(true) else settingsRepo.setAutoFrameRateFilms(true)
                            settingsRepo.setAutoFrameRatePrompted()
                        }
                    },
                    onDismiss = { scope.launch { settingsRepo.setAutoFrameRatePrompted() } },
                )
            }
            if (isFull && !inPip) {
                // Engine state still distinguishes the live edge from catch-up/archive playback for
                // controls such as direct number tuning. It must not gate the physical CH keys below.
                val isLiveStream = activeEngine.isLiveContent
                // Dedicated CH+/CH- belong to a Live TV/catch-up player for its whole lifetime. Do not
                // derive this callback from the active engine or current list readiness: both legitimately
                // go through short false/empty windows during startup and ExoPlayer/mpv handoffs. Browse
                // panels keep their configurable paging because PlayerHud exists only in full-screen here.
                val zap: ((Int) -> Unit)? =
                    if (zapSource == MainSection.LIVE_TV) liveVm::zap else null
                // Live rewind controls apply to a Live-TV channel (live OR its timeshift archive).
                val isLiveChannel = zapSource == MainSection.LIVE_TV
                // ...but NOT to a catch-up archive programme. That's VOD-style playback of a past
                // programme, so it gets the VOD engine toggle (reloads the same archive URL at the same
                // position on the other engine) rather than Live TV's compatibility toggle, which would
                // re-tune the live stream and jump the user to the current programme.
                val isTunedLive = isLiveChannel && !catchupActive
                // Sports Hub: the extras exist only while the playing channel is one of the match's.
                val sportsPlayback = koinInject<tv.own.owntv.features.sports.SportsPlayback>()
                val sportsSession by sportsPlayback.session.collectAsStateWithLifecycle()
                val sportsConfig by settingsRepo.activeSportsConfig.collectAsStateWithLifecycle(tv.own.owntv.core.sports.SportsConfig())
                val matchSession = sportsSession?.takeIf { s -> isTunedLive && s.options.any { it.channel.id == previewChannel?.id } }
                var showOtherChannels by remember { mutableStateOf(false) }
                // Names the catch-up button; the press asks again.
                val archiveHasGuide by produceState(false, previewChannel?.id, catchupActive) {
                    value = catchupActive || previewChannel?.takeIf { it.catchup }?.let { liveVm.hasGuideData(it) } == true
                }
                var archiveFor by remember { mutableStateOf<tv.own.owntv.core.database.entity.ChannelEntity?>(null) }
                // The programme on screen when the page was opened from an archive replay; null opens on yesterday.
                var archiveFocusMs by remember { mutableStateOf<Long?>(null) }
                var goalToast by remember { mutableStateOf<tv.own.owntv.core.sports.MatchAlert?>(null) }
                LaunchedEffect(isTunedLive) { if (isTunedLive) sportsPlayback.goals().collect { goalToast = it } }
                LaunchedEffect(goalToast) { if (goalToast != null) { kotlinx.coroutines.delay(GOAL_TOAST_MS); goalToast = null } }
                // A goal elsewhere: play that match's best channel if Find channels already found one,
                // else open its match page, where they can be found.
                val switchToMatch: (tv.own.owntv.core.sports.model.Match) -> Unit = { m ->
                    goalToast = null
                    scope.launch {
                        val options = sportsPlayback.channelsFor(m)
                        val best = options.firstOrNull()
                        if (best == null) {
                            sportsPlayback.pendingMatch.value = m to previewChannel
                            playback.exitPlayer()
                            onSelectSection(MainSection.SPORTS)
                        } else if (liveVm.ensurePlayingByIdAsync(best.channel.id, options.map { it.channel })) {
                            sportsPlayback.start(m, options)
                        }
                    }
                }
                val canToggleLiveBackend = isTunedLive && (!timeshifted || onLocalCopy) && previewChannel?.drmConfig == null
                val canToggleVodBackend = !isLiveStream && !isTunedLive
                val backendToggleLabel = when {
                    canToggleLiveBackend -> stringResource(if (!liveOnExo) R.string.player_engine_mpv else R.string.player_engine_exo)
                    canToggleVodBackend -> stringResource(if (vodAlternateActive) R.string.player_engine_exo else R.string.player_engine_mpv)
                    else -> null
                }
                val backendToggleActive = when {
                    canToggleLiveBackend -> !liveOnExo
                    canToggleVodBackend -> vodAlternateActive
                    else -> false
                }
                val onToggleBackend: (() -> Unit)? = when {
                    canToggleLiveBackend -> liveVm::toggleForceMpv
                    canToggleVodBackend -> player::togglePlaybackBackend
                    else -> null
                }
                val currentMeta by activeEngine.currentMeta.collectAsStateWithLifecycle()
                val playingSeries by seriesVm.playingSeries.collectAsStateWithLifecycle()
                val (hudEpisodes, hudEpisodesById) = rememberHudEpisodes(
                    isSeries = (zapSource == MainSection.SERIES || (currentMeta.seasonNumber != null && playingSeries != null)) && !isLiveChannel,
                    seriesVm = seriesVm,
                    currentMeta = currentMeta,
                )
                val liveNowNext by liveVm.nowNext.collectAsStateWithLifecycle()
                val (hudLiveChannels, hudLiveChannelsById) = rememberHudLiveChannels(
                    isLive = isTunedLive,
                    zapChannels = zapChannels,
                    playingChannel = previewChannel,
                    nowPlaying = overlayNowPlaying,
                    nowProgrammes = overlayProgrammes,
                    playingNowNext = liveNowNext,
                )
                val hudLiveEpgShelf = rememberHudLiveEpgShelfData(
                    isLive = isTunedLive,
                    playingChannel = previewChannel,
                    zapChannels = zapChannels,
                    liveChannelsById = hudLiveChannelsById,
                    liveVm = liveVm,
                    epgVm = epgVm,
                    nowNext = liveNowNext,
                )
                PlayerHud(
                    player = activeEngine, // HUD drives the active engine
                    onBack = playback.exitPlayer,
                    onPip = playback.dockPlayer, // PiP/dock works for live on either engine now
                    onAudioMode = playback.toAudioMode,
                    // The channel-list overlay draws ABOVE the HUD; while it's open the HUD goes inert so
                    // its hide/error focus grabs can't yank D-pad focus off the overlay.
                    inert = isPlayerHudInert(
                        showChannelList, showHistoryList, showCategoryBrowser, showSubtitleSearch, showLocalSubPicker,
                        showFolderSubs, showSubFolderPicker, showOtherChannels, showArchive = archiveFor != null,
                    ),
                    onChannelUp = zap?.let { z -> { z(-1) } },
                    onChannelDown = zap?.let { z -> { z(1) } },
                    onOpenChannelList = if (isTunedLive && liveCanZap) { { showChannelList = true } } else null,
                    onOpenEpisodes = if (zapSource == MainSection.SERIES) playback.exitPlayer else null,
                    onOpenGuide = if (isLiveChannel) {
                        {
                            openGuideFromPlayer(playback.exitPlayer, { state.hooks }, onSelectSection) {
                                previewChannel?.let { liveVm.revealChannel(it, from = zapListKey) }
                            }
                        }
                    } else {
                        null
                    },
                    liveNowNextFlow = if (isLiveChannel) liveVm.nowNext else null,
                    archiveNowNextFlow = if (isLiveChannel) liveVm.archiveNowNext else null,
                    // Live channels only, and only once Multiview is switched on: the channel on screen
                    // becomes tile 1 and the grid takes over. Everything it needs is already tuned.
                    onMultiview = if (multiviewEnabled && isTunedLive && previewChannel != null) {
                        { state.openMultiview(previewChannel) }
                    } else {
                        null
                    },
                    // The button exists only once the setting is on, and only on a live
                    // channel: there is nothing to record off a film that is already a file.
                    // The engine does not come into it. Recording fetches the channel itself rather
                    // than copying the open stream, so it works the same whichever engine is playing.
                    onRecordThis = previewChannel
                        ?.takeIf { recordWatchingEnabled && isTunedLive }
                        ?.let { channel -> { liveVm.togglePlayerRecording(channel) } },
                    recordingThis = playerRecording != null,
                    onOpenHistoryList = if (isTunedLive) { { showHistoryList = true } } else null,
                    onRewindLive = if (isTunedLive && canRewindLive) liveVm::rewindLive else null,
                    onForwardLive = if (isTunedLive) liveVm::forwardLive else null,
                    onGoToLive = if (isTunedLive) liveVm::goToLive else null,
                    onScrubLive = if (isTunedLive && canRewindLive) liveVm::scrubLive else null,
                    // Only collected where there is a timeline to draw them on.
                    liveProgrammes = if (isTunedLive && canRewindLive) timelineProgrammes else emptyList(),
                    liveGaps = liveVm::timeshiftGaps,
                    // "Go back to…" is the provider archive's: a copy saved on this device rewinds with the
                    // bar and the buttons, and must not show a catch-up control on a channel without catch-up.
                    jumpBackOptions = if (isTunedLive && previewChannel?.catchup == true) liveVm::currentJumpOptions else null,
                    onJumpBack = if (isTunedLive && previewChannel?.catchup == true) liveVm::jumpBackTo else null,
                    // False when the channel has no guide: the HUD then opens "Go back to…" as before.
                    onOpenArchive = if ((isTunedLive || catchupActive) && previewChannel?.catchup == true) {
                        {
                            val ch = previewChannel
                            if (ch != null && (catchupActive || liveVm.hasGuideData(ch))) {
                                archiveFocusMs = liveVm.currentCatchupProgrammeStartMs(); archiveFor = ch; true
                            } else false
                        }
                    } else null,
                    catchupOpensArchive = archiveHasGuide,
                    onPreviousChannel = if (isTunedLive && previousLiveChannel != null) liveVm::previousChannel else null,
                    jumpBackWindowSec = if (isTunedLive && previewChannel?.catchup == true) liveVm::currentCatchupWindowSec else null,
                    jumpBackProgrammeStart = if (isTunedLive && previewChannel?.catchup == true) liveVm::currentProgrammeStart else null,
                    // Non-null only while an archive is on screen, so movies, episodes and live TV get
                    // the single real clock and catch-up gets the pair.
                    watchingWallMs = { watchingWallState.value },
                    // "End of programme" only at the live edge: rewound, the programme on air is not the one being watched.
                    sleepProgrammeEndMs = if (isTunedLive && !timeshifted) { { liveVm.nowNext.value?.now?.stopMs } } else null,
                    liveLeftRightRewinds = liveLeftRightRewinds,
                    timeshiftOffsetSec = if (isTunedLive) { { timeshiftOffsetState.value } } else null,
                    onTuneToNumber = if (tv.own.owntv.player.numberKeysTune(directTuneEnabled, playerRemoteOptions) && isTunedLive && isLiveStream && !timeshifted && previewChannel != null) liveVm::tuneByNumber else null,
                    directTuneContextKey = previewChannel?.id ?: 0L,
                    remoteOptions = playerRemoteOptions,
                    // Live channel indicator so failure UI treats a live channel as live even before mpv opens it.
                    isLiveChannel = isTunedLive,
                    // Show the ACTUAL running backend (live compatibility toggle or VOD backend toggle),
                    // hidden while rewound into a non-local archive or on DRM-protected live channels.
                    backendToggleLabel = backendToggleLabel,
                    backendToggleActive = backendToggleActive,
                    onToggleBackend = onToggleBackend,
                    // A channel that failed on mpv is tuned afresh, ExoPlayer first; anything else retries its own engine.
                    onRetry = {
                        if (!isTunedLive || !liveVm.retryAfterMpv()) activeEngine.retry()
                    },
                    // ADD SUBTITLES entry: movies/episodes only, and only when the play path set an
                    // item context. Opens the OpenSubtitles search overlay below.
                    onSearchSubtitles = if (!isLiveStream && !isLiveChannel && subtitleContext != null) {
                        { showSubtitleSearch = true }
                    } else null,
                    // Local subtitle file: same movie/episode gating, no account needed.
                    onSelectLocalSubtitle = if (!isLiveStream && !isLiveChannel && subtitleContext != null) {
                        { showLocalSubPicker = true }
                    } else null,
                    // Subtitles from the chosen folder: the folder browser first while none is chosen.
                    onFindSubtitleInFolder = if (!isLiveStream && !isLiveChannel && subtitleContext != null) {
                        { if (subtitleFolder == null) showSubFolderPicker = true else showFolderSubs = true }
                    } else null,
                    // In-stream favorite toggle for the current channel/movie/series.
                    favorite = favorite.active,
                    onToggleFavorite = favorite.toggle,
                    // The zap banner's now/next. Collected inside the slot, so only the banner redraws.
                    zapGuide = if (isLiveChannel) {
                        {
                            val guide by liveVm.zapGuide.collectAsStateWithLifecycle()
                            tv.own.owntv.features.shell.components.ZapGuideLines(guide)
                        }
                    } else null,
                    zapChannel = if (isLiveChannel) {
                        val names = tv.own.owntv.features.live.LocalChannelNames.current
                        previewChannel?.let { tv.own.owntv.player.DirectTuneChannelInfo(it.number, it.name, it.logoUrl, shown = names.of(it)) }
                    } else null,
                    openingChannel = isTunedLive && openingChannel != null,
                    // Guide card for the playing channel (nowNext follows previewChannel = what's playing).
                    liveEpgCard = if (isLiveChannel) {
                        {
                            val epg by liveVm.nowNext.collectAsStateWithLifecycle()
                            val archiveEpg by liveVm.archiveNowNext.collectAsStateWithLifecycle()
                            val watching by liveVm.watchingWallMs.collectAsStateWithLifecycle()
                            // Stacked: what was on air at the replayed moment, then what is on air now.
                            // The live row is dimmed while an archive plays — it is context, not the
                            // thing being watched — and returns to full strength back at the live edge.
                            androidx.compose.foundation.layout.Column(
                                horizontalAlignment = androidx.compose.ui.Alignment.End,
                                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(7.dp),
                            ) {
                                if (watching != null) {
                                    tv.own.owntv.features.shell.components.LiveEpgCard(
                                        epg = archiveEpg,
                                        variant = tv.own.owntv.features.shell.components.EpgCardVariant.ARCHIVE,
                                        atMs = watching,
                                    )
                                }
                                tv.own.owntv.features.shell.components.LiveEpgCard(
                                    epg = epg,
                                    modifier = if (watching == null) Modifier else Modifier.alpha(0.55f),
                                )
                            }
                        }
                    } else null,
                    matchLine = matchSession?.takeIf { sportsConfig.scoreInInfoBar }?.let { s ->
                        { tv.own.owntv.features.sports.MatchScoreLine(sportsPlayback, s.match, sportsConfig.spoilerFree) }
                    },
                    onOtherChannels = matchSession?.takeIf { it.options.size > 1 }?.let { { showOtherChannels = true } },
                    otherChannelsCount = (matchSession?.options?.size ?: 1) - 1,
                    onToastOk = goalToast?.let { a -> { switchToMatch(a.match) } },
                    // The channel's other versions, read when the button is pressed; a pick is an
                    // ordinary tune, the same as picking it in the channel list.
                    sources = previewChannel?.takeIf { isTunedLive }?.let { ch ->
                        tv.own.owntv.player.HudSources(load = { channelVersions.of(ch) }, playingId = ch.id, onPick = liveVm::ensurePlaying)
                    },
                    episodes = hudEpisodes,
                    onPickEpisode = if (hudEpisodes.isNotEmpty()) {
                        { epId -> hudEpisodesById[epId]?.let { seriesVm.playEpisodeFromPlayer(it) } }
                    } else null,
                    liveChannels = hudLiveChannels,
                    onPickLiveChannel = if (hudLiveChannels.isNotEmpty()) {
                        { chId -> hudLiveChannelsById[chId]?.let { liveVm.ensurePlaying(it) } }
                    } else null,
                    liveEpgShelf = hudLiveEpgShelf,
                    onHudVisibilityChange = { liveHudVisible = it },
                    modifier = Modifier.fillMaxSize(),
                )
                goalToast?.let { a ->
                    tv.own.owntv.features.sports.GoalToast(a, Modifier.align(androidx.compose.ui.Alignment.TopEnd).padding(top = 45.mpx, end = 60.mpx).keepsToastBelow())
                }
                archiveFor?.let { ch ->
                    tv.own.owntv.features.epg.ProgrammeDayPage(
                        vm = epgVm,
                        channel = ch,
                        showNumber = directTuneEnabled,
                        focusStartMs = archiveFocusMs,
                        startDay = -1,
                        onWatch = { if (timeshifted || catchupActive) liveVm.goToLive() },
                        onPlayFromStart = { p -> liveVm.playCatchupProgramme(ch, p) },
                        onDismiss = { archiveFor = null },
                    )
                }
                if (showOtherChannels) {
                    val s = matchSession
                    if (s == null) showOtherChannels = false
                    else tv.own.owntv.features.sports.OtherChannelsPanel(
                        session = s,
                        playingId = previewChannel?.id,
                        onSwitch = { session, i -> liveVm.ensurePlaying(session.options[i].channel); showOtherChannels = false },
                        onDismiss = { showOtherChannels = false },
                    )
                }
                // OpenSubtitles search overlay (movies/episodes) — drawn above the HUD; the HUD is inert
                // while it's open so the D-pad stays on the overlay.
                if (showSubtitleSearch) {
                    tv.own.owntv.features.subtitles.SubtitleSearchScreen(
                        onDismiss = { showSubtitleSearch = false },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                // Local subtitle-file picker — hosted in a Dialog window, so D-pad focus
                // can't fall through to the HUD behind; picking imports a managed UTF-8 copy and
                // attaches it live to whichever engine is playing.
                if (showLocalSubPicker) {
                    tv.own.owntv.ui.components.StorageBrowser(
                        title = stringResource(R.string.content_subtitle_select_file),
                        mode = tv.own.owntv.ui.components.BrowseMode.FILE,
                        fileExtensions = setOf("srt", "ass", "ssa", "vtt", "webvtt"),
                        onPick = { file ->
                            showLocalSubPicker = false
                            scope.launch {
                                runCatching { subtitleController.applyLocal(file) }
                                    .onFailure { e ->
                                        state.showToast(e.message ?: subtitleLoadFailed, ToastKind.ERROR)
                                    }
                            }
                        },
                        onDismiss = { showLocalSubPicker = false },
                    )
                }
                if (showFolderSubs) {
                    tv.own.owntv.features.subtitles.FolderSubtitleScreen(
                        onChangeFolder = { showFolderSubs = false; showSubFolderPicker = true },
                        onFailed = { state.showToast(subtitleLoadFailed, ToastKind.ERROR) },
                        onDismiss = { showFolderSubs = false },
                    )
                }
                if (showSubFolderPicker) {
                    tv.own.owntv.ui.components.StorageBrowser(
                        title = stringResource(R.string.player_subtitle_folder_choose),
                        mode = tv.own.owntv.ui.components.BrowseMode.FOLDER,
                        onPick = { dir ->
                            showSubFolderPicker = false
                            scope.launch {
                                settingsRepo.setSubtitleFolder(dir.absolutePath)
                                showFolderSubs = true
                            }
                        },
                        onDismiss = { showSubFolderPicker = false },
                    )
                }
                // Programme reminders: when one comes up, ask to switch, switch, or only say so (the
                // Programme reminders setting) — over whatever is on screen, the player included.
                val reminderManager = koinInject<tv.own.owntv.core.reminder.ReminderManager>()
                val reminderMode by settingsRepo.reminderMode.collectAsStateWithLifecycle(tv.own.owntv.core.settings.SettingsRepository.ReminderMode.ASK)
                val dueReminder = rememberDueReminder(activeProfileId)
                val watchReminder: (tv.own.owntv.core.database.entity.ReminderEntity) -> Unit = { r ->
                    scope.launch {
                        reminderManager.dismiss(r.id)
                        if (liveVm.ensurePlayingByIdAsync(r.channelId)) playback.openFullscreen(MainSection.LIVE_TV)
                    }
                }
                val reminderText = dueReminder?.let { listOf(it.title, tv.own.owntv.features.epg.reminderEyebrow(it)).joinToString(" · ") }
                LaunchedEffect(dueReminder?.id, reminderMode) {
                    val r = dueReminder ?: return@LaunchedEffect
                    when (reminderMode) {
                        tv.own.owntv.core.settings.SettingsRepository.ReminderMode.SWITCH -> watchReminder(r)
                        tv.own.owntv.core.settings.SettingsRepository.ReminderMode.NOTIFY -> {
                            reminderText?.let { state.showToast(it) }
                            reminderManager.dismiss(r.id)
                        }
                        tv.own.owntv.core.settings.SettingsRepository.ReminderMode.ASK -> Unit
                    }
                }
                if (dueReminder != null && reminderMode == tv.own.owntv.core.settings.SettingsRepository.ReminderMode.ASK) {
                    tv.own.owntv.features.epg.ReminderPrompt(
                        reminder = dueReminder,
                        onWatch = { watchReminder(dueReminder) },
                        onDismiss = { scope.launch { reminderManager.dismiss(dueReminder.id) } },
                    )
                }
                // Back on a channel whose saved copy was kept: continue from there, or stay live.
                val timeshiftResumeAt by liveVm.timeshiftResumeAt.collectAsStateWithLifecycle()
                if (isFull && timeshiftResumeAt != null) {
                    tv.own.owntv.ui.components.TimeshiftResumeDialog(
                        onResume = liveVm::resumeTimeshift,
                        onGoLive = liveVm::dismissTimeshiftResume,
                    )
                }
                // Left — the playing channel's own provider category.
                if (showChannelList && isLiveChannel) {
                    if (showCategoryBrowser) {
                        // Second Left — every Live TV category beside the chosen one's channels. Back
                        // closes both panes and the list with them.
                        tv.own.owntv.features.shell.components.ChannelBrowserOverlay(
                            railItems = browserRailItems,
                            railCounts = browserRailCounts,
                            shownKey = peekKey,
                            channels = peekChannels,
                            channelsTitle = peekTitle,
                            playingId = previewChannel?.id,
                            entryChannelId = liveVm::peekEntryChannel,
                            onPickCategory = liveVm::peekCategory,
                            onFocusChannel = { liveVm.rememberPeekFocus(it.id) },
                            onWatch = { liveVm.watchFromPeek(it); showChannelList = false },
                            onDismiss = { liveVm.hideCategoryBrowser(); showChannelList = false },
                            nowPlaying = overlayNowPlaying,
                            nowProgrammes = overlayProgrammes,
                            onMinute = liveVm::refreshNowPlaying,
                            favoriteIds = overlayFavoriteIds,
                            playlistMarks = overlayPlaylistMarks,
                            showNumbers = directTuneEnabled,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (zapChannels.isNotEmpty()) {
                        // First Left — the channels of the current category. A browsed-to category may
                        // hold a single channel, so this renders for any non-empty list.
                        tv.own.owntv.features.shell.components.ChannelListOverlay(
                            channels = zapChannels,
                            currentId = previewChannel?.id,
                            nowPlaying = overlayNowPlaying,
                            nowProgrammes = overlayProgrammes,
                            onMinute = liveVm::refreshNowPlaying,
                            favoriteIds = overlayFavoriteIds,
                            playlistMarks = overlayPlaylistMarks,
                            title = zapOverlayTitle,
                            showNumbers = directTuneEnabled,
                            onSelect = { liveVm.ensurePlaying(it); showChannelList = false },
                            onDismiss = { showChannelList = false },
                            onOpenCategories = { liveVm.openChannelBrowser() },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                // Right — recently watched, to hop straight back to the previous channel.
                if (showHistoryList && isLiveChannel && historyChannels.isNotEmpty()) {
                    tv.own.owntv.features.shell.components.ChannelListOverlay(
                        channels = historyChannels,
                        currentId = previewChannel?.id,
                        nowPlaying = historyNowPlaying,
                        nowProgrammes = overlayProgrammes,
                        onMinute = liveVm::refreshNowPlaying,
                        favoriteIds = overlayFavoriteIds,
                        playlistMarks = overlayPlaylistMarks,
                        watchedAt = historyWatchedAt,
                        title = CategoryLabel(stringResource(R.string.content_category_recently_watched)),
                        showNumbers = directTuneEnabled,
                        alignEnd = true,
                        onSelect = { liveVm.ensurePlaying(it); showHistoryList = false },
                        onDismiss = { showHistoryList = false },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else if (!inPip) {
                MiniPlayer(
                    player = activeEngine,
                    onExpand = playback.expandPlayer,
                    onClose = playback.exitPlayer,
                    onCycleSize = { scope.launch { settingsRepo.setMiniPlayerSizePct(tv.own.owntv.core.player.MiniPlayerSize.next(miniSizePct)) } },
                    onCyclePosition = { scope.launch { settingsRepo.setMiniPlayerPosition(miniPos.next().name) } },
                    onAudioMode = playback.toAudioMode,
                    entryFocusRequester = state.miniEntryFocus,
                    onBack = { runCatching { state.shellContentFocus.requestFocus() } },
                    modifier = Modifier.fillMaxSize().onFocusChanged { state.miniHasFocus = it.hasFocus },
                )
            }
        }
      }
}

/** A goal toast stays this long. */
private const val GOAL_TOAST_MS = 8_000L
