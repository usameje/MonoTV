package tv.own.owntv.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.settings.PlayerRemoteOptions
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.components.formatTimestamp
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

internal enum class HudDialog {
    NONE, AUDIO, SUBS, SUBTITLE_STYLE, TIMING_SYNC, ADD_SUBS, MORE,
    SPEED, ZOOM, QUALITY, VOLUME, JUMP_BACK, SLEEP_TIMER, SOURCES,
}

/**
 * "Sources": the other versions of the live channel playing ([tv.own.owntv.core.live.ChannelVersions]).
 */
class HudSources(
    val load: suspend () -> List<tv.own.owntv.core.live.ChannelVersion>,
    val playingId: Long,
    val onPick: (tv.own.owntv.core.database.entity.ChannelEntity) -> Unit,
)

@Composable
fun PlayerHud(
    player: PlaybackEngine,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onPip: (() -> Unit)? = null,
    onAudioMode: (() -> Unit)? = null,
    onMultiview: (() -> Unit)? = null,
    onRecordThis: (() -> Unit)? = null,
    recordingThis: Boolean = false,
    inert: Boolean = false,
    onChannelUp: (() -> Unit)? = null,
    onChannelDown: (() -> Unit)? = null,
    onOpenChannelList: (() -> Unit)? = null,
    onOpenHistoryList: (() -> Unit)? = null,
    onOpenEpisodes: (() -> Unit)? = null,
    onOpenGuide: (() -> Unit)? = null,
    onRewindLive: (() -> Unit)? = null,
    onForwardLive: (() -> Unit)? = null,
    onGoToLive: (() -> Unit)? = null,
    onScrubLive: ((Int) -> Unit)? = null,
    liveProgrammes: List<LiveProgramme> = emptyList(),
    liveGaps: () -> List<LongRange> = { emptyList() },
    liveNowNextFlow: StateFlow<EpgNowNext?>? = null,
    archiveNowNextFlow: StateFlow<EpgNowNext?>? = null,
    jumpBackOptions: (() -> List<Int>)? = null,
    onJumpBack: ((Int) -> Unit)? = null,
    onOpenArchive: (suspend () -> Boolean)? = null,
    catchupOpensArchive: Boolean = false,
    onPreviousChannel: (() -> Unit)? = null,
    jumpBackWindowSec: (() -> Int)? = null,
    jumpBackProgrammeStart: (suspend () -> tv.own.owntv.core.live.CatchupProgrammeStart?)? = null,
    timeshiftOffsetSec: (() -> Int?)? = null,
    onTuneToNumber: (suspend (Int) -> DirectTuneResult)? = null,
    directTuneContextKey: Long = 0L,
    remoteOptions: PlayerRemoteOptions = PlayerRemoteOptions(),
    isLiveChannel: Boolean = false,
    backendToggleLabel: String? = null,
    backendToggleActive: Boolean = false,
    onToggleBackend: (() -> Unit)? = null,
    onRetry: () -> Unit = { player.retry() },
    onSearchSubtitles: (() -> Unit)? = null,
    onSelectLocalSubtitle: (() -> Unit)? = null,
    onFindSubtitleInFolder: (() -> Unit)? = null,
    favorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    liveEpgCard: (@Composable () -> Unit)? = null,
    zapGuide: (@Composable () -> Unit)? = null,
    zapChannel: DirectTuneChannelInfo? = null,
    openingChannel: Boolean = false,
    watchingWallMs: (() -> Long?)? = null,
    sleepProgrammeEndMs: (() -> Long?)? = null,
    liveLeftRightRewinds: Boolean = false,
    matchLine: (@Composable () -> Unit)? = null,
    onOtherChannels: (() -> Unit)? = null,
    otherChannelsCount: Int = 0,
    onToastOk: (() -> Unit)? = null,
    sources: HudSources? = null,
    episodes: List<HudEpisodeItem> = emptyList(),
    onPickEpisode: ((Long) -> Unit)? = null,
    liveChannels: List<HudLiveChannelItem> = emptyList(),
    onPickLiveChannel: ((Long) -> Unit)? = null,
    liveEpgShelf: HudLiveEpgShelfData? = null,
    onHudVisibilityChange: ((Boolean) -> Unit)? = null,
) {
    val timeshiftOffset: () -> Int? = { timeshiftOffsetSec?.invoke() }
    val layoutDirection = LocalLayoutDirection.current
    val isPlaying by player.isPlaying.collectAsStateWithLifecycle()
    val position = player.position.collectAsStateWithLifecycle()
    val duration by player.duration.collectAsStateWithLifecycle()
    val buffering by player.buffering.collectAsStateWithLifecycle()
    val engineError by player.error.collectAsStateWithLifecycle()
    val error = engineError.takeUnless { openingChannel }
    val errorInfo by player.errorInfo.collectAsStateWithLifecycle()
    val providerBackOff by player.providerBackOff.collectAsStateWithLifecycle()
    val stalledSinceMs by player.stalledSinceMs.collectAsStateWithLifecycle()
    val nav by player.nav.collectAsStateWithLifecycle()
    val volume by player.volume.collectAsStateWithLifecycle()
    val videoRes by player.videoRes.collectAsStateWithLifecycle()
    val videoFps by player.videoFps.collectAsStateWithLifecycle()
    val streamChips by player.streamChips.collectAsStateWithLifecycle()
    val backendLabel by player.backendLabel.collectAsStateWithLifecycle()
    val audioDelayMs by player.audioDelayMs.collectAsStateWithLifecycle()
    val tunneled by player.audioDelayTunneled.collectAsStateWithLifecycle()
    val audioDelayRemembered by player.audioDelayRemembered.collectAsStateWithLifecycle()
    val zoomMode by player.zoomMode.collectAsStateWithLifecycle()
    val speed by player.speed.collectAsStateWithLifecycle()
    val currentMeta by player.currentMeta.collectAsStateWithLifecycle()
    val isLive = player.isLiveContent
    val isLiveSession = isLive || isLiveChannel
    val liveFailure = rememberLiveFailure(isLiveSession, error, errorInfo?.reason)

    val nextUp by player.nextUp.collectAsStateWithLifecycle()
    val stopsAtItemEnd by player.stopsAtItemEnd.collectAsStateWithLifecycle()

    var dialog by remember { mutableStateOf(HudDialog.NONE) }
    var activeShelf by remember { mutableStateOf(HudShelf.NONE) }
    val playFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    val catchFocus = remember { FocusRequester() }
    val nextFocus = remember { FocusRequester() }
    val seekFocus = remember { FocusRequester() }
    val skipFocus = remember { FocusRequester() }
    var focusSeekOnShow by remember { mutableStateOf(false) }

    val skip = koinInject<SkipSegmentController>()
    val activeSkip by skip.active.collectAsStateWithLifecycle()
    val upNext by skip.upNext.collectAsStateWithLifecycle()
    val autoPlayNext by skip.autoPlayNext.collectAsStateWithLifecycle()
    val skipButtonShow by skip.buttonShow.collectAsStateWithLifecycle()

    var autoNextDismissed by remember { mutableStateOf(false) }
    val msToAdvance: () -> Long = { if (!isLive && duration > 0L) upNext.advanceAtMs - position.value else Long.MAX_VALUE }
    val nextCardDue by remember(isLive, duration, upNext, autoPlayNext) {
        derivedStateOf { !isLive && nextCardDue(position.value, duration, upNext, autoPlayNext) }
    }
    val cardDueNow by rememberUpdatedState(nextCardDue)
    LaunchedEffect(nextUp, nav.hasNext) {
        snapshotFlow { cardDueNow }.first { !it }
        autoNextDismissed = false
    }
    val nextDue = !isLive && error == null && nav.hasNext && nextUp != null && !stopsAtItemEnd &&
        nextCardDue && !autoNextDismissed
    val showNextCard = nextDue && !upNext.notice
    val showNextNotice = nextDue && upNext.notice

    var controlsVisible by remember { mutableStateOf(true) }
    var showInfo by remember { mutableStateOf(false) }
    var quickSeek by remember { mutableStateOf<QuickSeekCue?>(null) }
    var quickSeekTick by remember { mutableIntStateOf(0) }
    val reportContext = LocalContext.current
    val reportResources = LocalResources.current
    var wakeTick by remember { mutableIntStateOf(0) }
    val menuOrShelfOpen = dialog != HudDialog.NONE || activeShelf != HudShelf.NONE
    val vodScrub = rememberVodScrubState(player, cancelNow = isLive || error != null || menuOrShelfOpen || inert) { keep ->
        if (keep) wakeTick++ else controlsVisible = false
    }
    val forceShow = (error != null && liveFailure == null) || menuOrShelfOpen || vodScrub.active
    LaunchedEffect(dialog) { if (dialog != HudDialog.NONE) activeShelf = HudShelf.NONE }
    LaunchedEffect(controlsVisible, menuOrShelfOpen, error, inert) {
        if (controlsVisible || menuOrShelfOpen || error != null || inert) quickSeek = null
    }
    LaunchedEffect(controlsVisible, activeShelf) {
        onHudVisibilityChange?.invoke(controlsVisible || activeShelf != HudShelf.NONE)
    }
    BackHandler(enabled = vodScrub.active) { vodScrub.cancel() }
    BackHandler(enabled = controlsVisible && !forceShow && liveFailure == null) { controlsVisible = false }

    val canZap = onChannelUp != null && onChannelDown != null
    var channelFlash by remember { mutableIntStateOf(0) }
    var showFlash by remember { mutableStateOf(false) }
    var streamInfoRows by remember(player) { mutableStateOf<List<StreamInfoRow>>(emptyList()) }
    LaunchedEffect(channelFlash) { if (channelFlash > 0) { showFlash = true; delay(3000); showFlash = false } }
    LaunchedEffect(controlsVisible) { if (controlsVisible) showFlash = false }

    val toast = rememberInAppToast()
    val skipWindowOpen by remember(activeSkip, skipButtonShow) {
        derivedStateOf {
            val a = activeSkip
            a != null && skipButtonShow.showsAt(position.value - a.enteredAtMs)
        }
    }
    val showSkipPill = activeSkip != null && !isLive && error == null && !showNextCard && !showNextNotice &&
        !vodScrub.active && (skipWindowOpen || controlsVisible)
    val smoothnessHint by player.smoothnessHint.collectAsStateWithLifecycle()
    val smoothnessHintText = stringResource(R.string.player_smoothness_hint)
    LaunchedEffect(smoothnessHint) {
        if (smoothnessHint) toast.show(smoothnessHintText, durationMs = 6_000)
    }

    val directTune = rememberDirectTuneController(
        onTuneToNumber = onTuneToNumber,
        directTuneContextKey = directTuneContextKey,
        inert = inert,
        dialog = dialog,
        isPlaying = isPlaying,
        buffering = buffering,
        hasError = error != null,
    )
    val zap: (Int) -> Unit = { d ->
        directTune.cancel()
        if (!forceShow) controlsVisible = false
        (if (d < 0) onChannelUp else onChannelDown)?.invoke()
        channelFlash++
    }
    val hudScope = rememberCoroutineScope()

    LaunchedEffect(forceShow, liveFailure != null) {
        if (forceShow) controlsVisible = true else if (liveFailure != null) controlsVisible = false
    }
    LaunchedEffect(controlsVisible, showFlash, streamChips, videoRes, videoFps, player) {
        if (controlsVisible || showFlash) {
            player.refreshStreamChips()
            streamInfoRows = player.streamInfo()
        }
    }
    DisposableEffect(showInfo, player) {
        if (showInfo) player.refreshStreamChips()
        player.setBitrateTrackingEnabled(showInfo)
        onDispose { player.setBitrateTrackingEnabled(false) }
    }
    LaunchedEffect(controlsVisible, wakeTick, forceShow, inert) {
        if (controlsVisible && !forceShow && !inert) {
            delay(4500)
            controlsVisible = false
        }
    }

    val skipPillTakesFocus = showSkipPill && !controlsVisible
    var hudHasFocus by remember { mutableStateOf(false) }
    val focusLost = (liveFailure != null || error != null) && !hudHasFocus
    LaunchedEffect(controlsVisible, error, dialog, activeShelf, inert, showNextCard, skipPillTakesFocus, liveFailure?.button, focusLost, vodScrub.active) {
        if (menuOrShelfOpen || inert) return@LaunchedEffect
        if (showNextCard) { runCatching { nextFocus.requestFocus() }; return@LaunchedEffect }
        if (liveFailure != null) {
            val target = if (liveFailure.button == FailureButton.NONE) catchFocus else retryFocus
            runCatching { target.requestFocus() }
            return@LaunchedEffect
        }
        if (controlsVisible) {
            val toSeek = focusSeekOnShow
            focusSeekOnShow = false
            when {
                error != null -> runCatching { retryFocus.requestFocus() }
                vodScrub.active || toSeek -> runCatching { seekFocus.requestFocus() }.onFailure { runCatching { playFocus.requestFocus() } }
                else -> runCatching { playFocus.requestFocus() }
            }
        } else if (skipPillTakesFocus) {
            runCatching { skipFocus.requestFocus() }.onFailure { runCatching { catchFocus.requestFocus() } }
        } else {
            runCatching { catchFocus.requestFocus() }
        }
    }

    val reportDuration = duration.takeIf { it > 0 }?.let { formatTime(it) }
    val reportSavedMessage = stringResource(R.string.player_report_saved)
    val onReport: () -> Unit = {
        val meta = player.currentMeta.value
        val reportPosition = formatTimestamp(reportResources, position.value)
        hudScope.launch {
            val snapshot = buildString {
                appendLine(player.streamInfo().joinToString("\n") { (k, v) -> "  $k: $v" })
                appendLine("  position: $reportPosition${reportDuration?.let { " / $it" }.orEmpty()}")
            }
            PlaybackErrorLog.report(
                context = reportContext,
                engine = backendLabel ?: "?",
                live = isLive,
                title = meta.title,
                snapshot = snapshot,
            )
        }
        toast.show(reportSavedMessage, kind = ToastKind.SUCCESS)
    }

    val onGuideOrArchive: (() -> Unit)? = when {
        onJumpBack != null || onOpenArchive != null -> {
            { hudScope.launch { if (onOpenArchive?.invoke() != true) dialog = HudDialog.JUMP_BACK } }
        }
        onOpenGuide != null -> onOpenGuide
        else -> null
    }

    val failureButton = liveFailure != null && liveFailure.button != FailureButton.NONE
    val spacing = MonoThemeTokens.spacing
    val hasShelf = if (isLive) {
        liveEpgShelf != null || (liveChannels.isNotEmpty() && onPickLiveChannel != null)
    } else {
        episodes.isNotEmpty() && onPickEpisode != null
    }
    val openShelf: (() -> Unit)? = if (hasShelf) {
        { activeShelf = if (isLive) HudShelf.LIVE_ON_NOW else HudShelf.VOD_EPISODES }
    } else null

    val tuned = (directTune.tuneOsd as? TuneOsd.Tuned)?.info
    val zapPeekVisible = shouldShowLiveZapPeek(isLiveSession, showFlash, tuned != null, controlsVisible, menuOrShelfOpen, error != null, liveFailure != null)
    val dismissZapPeek: () -> Unit = { showFlash = false; if (directTune.tuneOsd is TuneOsd.Tuned) directTune.tuneOsd = null }
    BackHandler(enabled = zapPeekVisible && !directTune.digitsActive, onBack = dismissZapPeek)

    // Strict LTR layout geometry across the entire player HUD, shelves, bars, and panels;
    // Arabic/RTL text shapes naturally inside MonoText via TextDirection.Content.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        ProvidePlayerCinemaTheme {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .onFocusChanged { hudHasFocus = it.hasFocus }
                    .playerHudKeys(
                    directTune = directTune,
                    remoteOptions = remoteOptions,
                    layoutDirection = layoutDirection,
                    controlsVisible = controlsVisible,
                    inert = inert || activeShelf != HudShelf.NONE,
                    dialog = dialog,
                    showNextNotice = showNextNotice,
                    showNextCard = showNextCard,
                    showSkipPill = showSkipPill,
                    liveFailure = liveFailure,
                    hasError = error != null,
                    isLive = isLiveSession,
                    duration = duration,
                    canZap = canZap,
                    hasDirectTune = onTuneToNumber != null,
                    liveLeftRightRewinds = liveLeftRightRewinds,
                    onDismissNextNotice = { autoNextDismissed = true; player.cancelAutoNext() },
                    onZap = zap,
                    onOpenDialog = { dialog = it },
                    onToggleInfo = { showInfo = !showInfo },
                    onControlsVisibleChange = { controlsVisible = it },
                    onChannelFlash = { channelFlash++ },
                    onOpenChannelList = onOpenChannelList,
                    onOpenHistoryList = onOpenHistoryList,
                    onScrubLive = onScrubLive?.let { scrub ->
                        { deltaSec ->
                            scrub(deltaSec)
                            quickSeek = QuickSeekCue(forward = deltaSec < 0, tick = ++quickSeekTick)
                        }
                    },
                    onSeekVod = { back ->
                        player.seekBy(if (back) -QUICK_SEEK_STEP_MS else QUICK_SEEK_STEP_MS)
                        quickSeek = QuickSeekCue(forward = !back, tick = ++quickSeekTick)
                    },
                    onFocusSeekOnShow = { focusSeekOnShow = true },
                    onToastOk = onToastOk,
                    onWake = { wakeTick++ },
                    isScrubbingVod = vodScrub.active,
                    onStepVodScrub = { fwd, repeat -> vodScrub.stepFromKey(fwd, repeat, player.seekStepMs.value, position.value, duration, controlsVisible) },
                    onCommitVodScrub = { vodScrub.commit() },
                    onCancelVodScrub = { vodScrub.cancel() },
                    zapPeekVisible = zapPeekVisible,
                    onDismissZapPeek = dismissZapPeek,
                ),
        ) {
            if (!controlsVisible && !showNextCard && !menuOrShelfOpen) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .focusRequester(catchFocus)
                        .focusable(enabled = !failureButton)
                        .onKeyEvent { e ->
                            if (e.type == KeyEventType.KeyDown && e.key != Key.Back && !zapPeekVisible) {
                                controlsVisible = liveFailure == null
                                true
                            } else false
                        },
                )
            }

            if (showInfo && !menuOrShelfOpen) {
                StreamInfoOverlay(
                    player = player,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(
                            start = spacing.tvSafeHorizontal,
                            top = if (controlsVisible) 136.dp else spacing.tvSafeVertical,
                        ),
                )
            }

            HudTopStartOsd(
                player = player,
                liveFailure = liveFailure,
                error = error,
                errorReason = errorInfo?.reason,
                tuned = tuned,
                zapChannel = zapChannel,
                remoteOptions = remoteOptions,
                canZap = canZap,
                retryFocus = retryFocus,
                onRetry = onRetry,
                onBack = onBack,
                tuneOsd = directTune.tuneOsd,
            )

            if (!menuOrShelfOpen) {
                RecordingBadge(modifier = Modifier.align(Alignment.TopEnd))
            }

            val fpsChip = videoFps?.takeIf { it > 0f }?.let { stringResource(R.string.player_badge_fps, it.roundToInt()) }
            val specs = if (openingChannel) emptyList() else formatTechSpecs(streamChips, videoRes, fpsChip, backendLabel, streamInfoRows, videoFps)

            if (menuOrShelfOpen && error == null) {
                if (!isLive) {
                    HudMinimalHeaderLayer(player, false, null, null, null, watchingWallMs)
                }
                if (activeShelf != HudShelf.NONE && dialog == HudDialog.NONE) {
                    HudExpandedShelfOverlay(
                        shelf = activeShelf,
                        episodes = episodes,
                        liveChannels = liveChannels,
                        liveEpgShelf = liveEpgShelf,
                        onPickEpisode = { id -> onPickEpisode?.invoke(id) },
                        onPickChannel = { id -> onPickLiveChannel?.invoke(id) },
                        onClose = { activeShelf = HudShelf.NONE },
                        modifier = Modifier.align(Alignment.BottomStart),
                    )
                }
            } else if (controlsVisible && error == null) {
                HudControlsLayer(
                    HudControlsModel(
                        player = player,
                        isLive = isLive,
                        isPlaying = isPlaying,
                        position = { position.value },
                        duration = duration,
                        nav = nav,
                        specs = specs,
                        opening = (tuned ?: zapChannel).takeIf { openingChannel },
                        timeshiftOffset = timeshiftOffset,
                        watchingWallMs = watchingWallMs,
                        liveProgrammes = liveProgrammes,
                        liveGaps = liveGaps,
                        liveNowNextFlow = liveNowNextFlow,
                        archiveNowNextFlow = archiveNowNextFlow,
                        matchLine = matchLine,
                        playFocus = playFocus,
                        seekFocus = seekFocus,
                        skipFocus = skipFocus,
                        showSkipPill = showSkipPill,
                        recordingThis = recordingThis,
                        catchupOpensArchive = catchupOpensArchive,
                        episodes = episodes,
                        liveChannels = liveChannels,
                        onOpenGuideOrArchive = onGuideOrArchive,
                        onGoToLive = onGoToLive,
                        onScrubLive = onScrubLive,
                        onRecordThis = onRecordThis,
                        onMultiview = onMultiview,
                        onOpenDialog = { dialog = it },
                        onOpenShelf = openShelf,
                        scrubbingVod = vodScrub.active,
                        scrubPositionMs = vodScrub.previewPositionMs,
                    ),
                )
            } else if (zapPeekVisible) {
                HudLiveZapBottomPeekLayer(player, tuned ?: zapChannel, specs, timeshiftOffset(), watchingWallMs, liveNowNextFlow, archiveNowNextFlow, matchLine)
            }

            if (!menuOrShelfOpen) {
                HudNextEpisodeOverlays(
                    currentSeason = currentMeta.seasonNumber,
                    nextUp = nextUp,
                    controlsVisible = controlsVisible,
                    showNextCard = showNextCard,
                    showNextNotice = showNextNotice,
                    dialog = dialog,
                    inert = inert,
                    autoPlayNext = autoPlayNext,
                    msToAdvance = msToAdvance,
                    nextFocus = nextFocus,
                    upNext = upNext,
                    activeSkip = activeSkip,
                    showSkipPill = showSkipPill,
                    skipFocus = skipFocus,
                    onPlayNow = { autoNextDismissed = true; player.next() },
                    onStay = { autoNextDismissed = true; player.cancelAutoNext() },
                    onSkip = { skip.skip() },
                    onShowControls = { controlsVisible = true },
                )
            }

            HudBufferingOverlay(
                hasError = error != null,
                buffering = buffering && !vodScrub.active,
                stalledSinceMs = stalledSinceMs,
                providerBackOff = providerBackOff,
            )

            if (!controlsVisible && !menuOrShelfOpen && error == null) {
                CinemaQuickSeekOverlay(
                    cue = quickSeek,
                    onExpired = { quickSeek = null },
                )
            }
        }

        val moreArgs = MorePanelArgs(
            player = player,
            zoomMode = zoomMode,
            speed = speed,
            volume = volume,
            hasSources = sources != null,
            backendToggleLabel = backendToggleLabel,
            backendToggleActive = backendToggleActive,
            infoOn = showInfo,
            favorite = favorite,
            recordingThis = recordingThis,
            otherChannelsCount = otherChannelsCount,
            onToggleBackend = onToggleBackend,
            onOpenDialog = { dialog = it },
            onPip = onPip,
            onAudioMode = onAudioMode,
            onMultiview = onMultiview,
            onRecordThis = onRecordThis,
            onToggleFavorite = onToggleFavorite,
            onPreviousChannel = onPreviousChannel,
            onOtherChannels = onOtherChannels,
            onToggleInfo = { showInfo = !showInfo },
            onReport = onReport,
            onDismiss = { dialog = HudDialog.NONE },
        )

        HudDialogHost(
            dialog = dialog,
            player = player,
            moreArgs = moreArgs,
            audioDelayMs = audioDelayMs,
            tunneled = tunneled,
            audioDelayRemembered = audioDelayRemembered,
            speed = speed,
            zoomMode = zoomMode,
            sources = sources,
            sleepProgrammeEndMs = sleepProgrammeEndMs,
            jumpBackOptions = jumpBackOptions,
            jumpBackWindowSec = jumpBackWindowSec,
            jumpBackProgrammeStart = jumpBackProgrammeStart,
            onJumpBack = onJumpBack,
            onSearchSubtitles = onSearchSubtitles,
            onSelectLocalSubtitle = onSelectLocalSubtitle,
            onFindSubtitleInFolder = onFindSubtitleInFolder,
            onSwitchDialog = { dialog = it },
            onDismissDialog = { dialog = HudDialog.NONE },
        )
        }
    }
}
