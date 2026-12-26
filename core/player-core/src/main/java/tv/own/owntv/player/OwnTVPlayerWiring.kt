package tv.own.owntv.player

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import tv.own.owntv.core.files.LocalFileProgressStore
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.player.MpvCodecPolicy.glUnsupported

/**
 * Constructs and wires [OwnTVPlayer]'s internal collaborators in the exact original initialization
 * order. Every state field and collaborator is created and bound before [startCollectors] launches
 * any coroutine or settings observer.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class OwnTVPlayerWiring(
    context: Context,
    settings: SettingsRepository,
    connectivity: tv.own.owntv.core.network.ConnectivityObserver,
    streamingHttp: tv.own.owntv.core.network.StreamingHttpClient,
    diagnostics: PlayerDiagnostics,
    proxyHolder: tv.own.owntv.core.network.ProxyConfigHolder,
    vodEngineStore: tv.own.owntv.core.player.VodEngineStore,
    localeStore: LocaleStore,
    playbackPrefs: tv.own.owntv.core.player.PlaybackPrefsStore,
    originalLanguage: tv.own.owntv.core.metadata.OriginalLanguageLookup,
    localProgress: LocalFileProgressStore?,
) {
    val toastRenderer = PlayerToastRenderer(context, localeStore)
    val state = PlayerSessionState()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private fun onMain(block: () -> Unit) {
        mainHandler.post(block)
    }

    val queue = PlaybackQueue(
        activeLocalFile = { localFiles.activeLocalFile.value },
        currentUrl = { state.currentUrl },
        onLoadItem = { loadPipeline.loadItem(it, startPositionMs = 0) },
        onQueueItemChanged = { state.queueItemChanged.tryEmit(it) },
    )

    val localFiles = LocalFileSession(
        scope = scope,
        localProgress = localProgress,
        contentFds = ContentFds(context),
        currentMeta = { state.currentMeta.value },
        durationMs = { state.duration.value },
        positionMs = { state.position.value },
        playbackStarted = { state.playbackStarted.value },
        onMain = ::onMain,
    )

    val coreSession: MpvCoreSession = MpvCoreSession(
        context = context,
        settings = settings,
        diagnostics = diagnostics,
        proxyHolder = proxyHolder,
        scope = scope,
        localFiles = localFiles,
        directRender = state.directRender,
        settingsBinder = { settingsBinder },
        errorFlow = { state.error },
        errorInfo = { state.errorInfo },
        load = { state.load },
        loadGeneration = { state.loadGeneration },
        bumpLoadGeneration = { state.loadGeneration++ },
        isLiveContent = { state.isLiveContent },
        exoActive = { exoHandoff.exoActive },
        surfaceAttached = { state.surfaceAttached },
        setSurfaceAttached = { state.surfaceAttached = it },
        attachedSurface = { state.attachedSurface },
        clearPendingUrl = { state.pendingUrl = null },
        setIsPlaying = { state.isPlaying.value = it },
        bumpSurfaceResetToken = { state.surfaceResetToken.value++ },
        currentMetaSnapshot = state::currentMetaSnapshot,
        effectiveUserAgent = state::effectiveUserAgent,
        currentHeaders = { state.currentHeaders },
        mediaSpec = state::mediaSpec,
        onMain = ::onMain,
        onEndFile = { recoveryCoordinator.onEndFile(it) },
        onStop = { transportControls.stop() },
        eventObserver = { coreObservers },
        logObserver = { coreObservers.logObserver },
    )

    val settingsBinder: MpvSettingsBinder = MpvSettingsBinder(
        context = context,
        settings = settings,
        connectivity = connectivity,
        vodEngineStore = vodEngineStore,
        scope = scope,
        directRender = state.directRender,
        audioDelayMs = state.audioDelayMs,
        seekStepMs = state.seekStepMs,
        isInitialized = { coreSession.initialized },
        isLiveContent = { state.isLiveContent },
        surfaceAttached = { state.surfaceAttached },
        lowSpecDevice = { coreSession.lowSpecDevice },
        playerBudget = { coreSession.playerBudget },
        cacheTrimmed = { coreSession.cacheTrimmed },
        item = { state.item },
        exoActive = { exoHandoff.exoActive },
        exoEngine = { exoHandoff.exoEngine },
        setUsedTrimmedProbe = { state.usedTrimmedProbe = it },
        mpvAsync = coreSession::mpvAsync,
        reloadCurrentInPlace = { loadPipeline.reloadCurrentInPlace() },
        rebuildExoInPlace = { exoHandoff.rebuildExoInPlace() },
        applyMpvVideoQuality = { with(trackManager) { applyMpvVideoQuality() } },
        resumeLiveOnNetworkBack = { recoveryCoordinator.resumeLiveOnNetworkBack() },
    )

    val mpvLiveProbes = MpvLiveProbes(
        streamingHttp = streamingHttp,
        scope = scope,
        load = { state.load },
        item = { state.item },
        currentUrl = { state.currentUrl },
        isLiveContent = { state.isLiveContent },
        loadGeneration = { state.loadGeneration },
        currentHeaders = { state.currentHeaders },
        effectiveUserAgent = state::effectiveUserAgent,
        reconnectUrlProvider = { state.reconnectUrlProvider },
        stopMpv = { reason, onStopped ->
            coreSession.mpvAsync {
                try { with(coreSession) { stopWithStopClassification(reason) } } finally { onStopped() }
            }
        },
        reloadLive = { url -> loadPipeline.reloadLive(url, resetRetries = false) },
        openHls = { url -> loadPipeline.loadUrl(url, state.currentMetaSnapshot(), isLive = true, startPositionMs = 0L, resetRetries = false) },
        showLiveOpenFailure = { recoveryCoordinator.showLiveOpenFailure() },
        applyMpvVideoQuality = { coreSession.mpvAsync { with(trackManager) { applyMpvVideoQuality() } } },
    )

    val mpvStreamInfo = MpvStreamInfo(
        mpv = { coreSession.mpv },
        mpvExecutor = coreSession.mpvExecutor,
        load = { state.load },
        item = { state.item },
        streamChips = state.streamChips,
        videoRes = state.videoRes,
        videoFps = state.videoFps,
        directRender = state.directRender,
        exoActive = { exoHandoff.exoActive },
        exoCurrentFps = { exoHandoff.exoEngine?.currentFps() },
        exoCurrentBitrateMbps = { exoHandoff.exoEngine?.currentBitrateMbps() },
        exoStreamInfo = { exoHandoff.exoEngine?.streamInfo().orEmpty() },
        currentUrl = { state.currentUrl },
        isLiveContent = { state.isLiveContent },
        prerollOverrideSecs = { settingsBinder.prerollOverrideSecs },
        multichannelAllowed = { settingsBinder.multichannelAllowed() },
    )

    val trackManager: MpvTrackManager = MpvTrackManager(
        scope = scope,
        prefsFor = { playbackPrefs.prefsFor(it) },
        tracksFor = { playbackPrefs.tracksFor(it) },
        rememberAudioLangStore = { key, lang -> playbackPrefs.rememberAudioLang(key, lang) },
        rememberSubtitleLangStore = { key, lang -> playbackPrefs.rememberSubtitleLang(key, lang) },
        originalLanguageOf = { originalLanguage.of(it) },
        audioCount = state.audioCount,
        subCount = state.subCount,
        audioDelayRemembered = state.audioDelayRemembered,
        audioOnly = { state.audioOnly.value },
        isInitialized = { coreSession.initialized },
        mpv = { coreSession.mpv },
        isLiveContent = { state.isLiveContent },
        currentUrl = { state.currentUrl },
        loadGeneration = { state.loadGeneration },
        load = { state.load },
        item = { state.item },
        exoActive = { exoHandoff.exoActive },
        exoEngine = { exoHandoff.exoEngine },
        glUnsupported = { glUnsupported },
        preferSdr = { settingsBinder.preferSdr },
        qualityCap = { settingsBinder.qualityCap() },
        softwareAbove1080p = { settingsBinder.softwareAbove1080p },
        prefAudioLang = { settingsBinder.prefAudioLang },
        applyAudioDelay = { settingsBinder.applyAudioDelay(it) },
        setZoomMode = { transportControls.setZoomMode(it) },
        setVolume = { transportControls.setVolume(it) },
        setCcSoftwareOverride = { transportControls.setCcSoftwareOverride(it) },
        handoffToExo = { exoHandoff.handoffToExo(it) },
        revertToMpv = { sid -> exoHandoff.revertToMpv(thenSelectSid = sid) },
        toastFailure = { transportControls.toast(toastRenderer.render(it)) },
        mpvAsync = coreSession::mpvAsync,
    )

    val decodeRescue: MpvDecodeRescue = MpvDecodeRescue(
        context = context,
        scope = scope,
        settingsBinder = settingsBinder,
        buffering = state.buffering,
        position = state.position,
        isLiveContent = { state.isLiveContent },
        currentUrl = { state.currentUrl },
        loadGeneration = { state.loadGeneration },
        load = { state.load },
        item = { state.item },
        lastVideoHeightPx = { state.lastVideoHeightPx },
        glUnsupported = { glUnsupported },
        currentMetaSnapshot = state::currentMetaSnapshot,
        resolutionLabel = { state.resolutionLabel(it) },
        loadUrl = { url, meta, isLive, startPositionMs, resetRetries ->
            loadPipeline.loadUrl(url, meta, isLive, startPositionMs, resetRetries = resetRetries)
        },
        mpvAsync = coreSession::mpvAsync,
    )

    val watchdogs: MpvWatchdogs = MpvWatchdogs(
        scope = scope,
        diagnostics = diagnostics,
        connectivity = connectivity,
        mpvStreamInfo = mpvStreamInfo,
        isPlaying = state.isPlaying,
        position = state.position,
        buffering = state.buffering,
        error = state.error,
        errorInfo = state.errorInfo,
        audioOnly = state.audioOnly,
        audioOnlyMedia = state.audioOnlyMedia,
        archiveStalled = state.archiveStalled,
        lowSpecDevice = { coreSession.lowSpecDevice },
        isLiveContent = { state.isLiveContent },
        currentUrl = { state.currentUrl },
        loadGeneration = { state.loadGeneration },
        load = { state.load },
        item = { state.item },
        exoActive = { exoHandoff.exoActive },
        currentMetaSnapshot = state::currentMetaSnapshot,
        archiveHlsFallbackUrl = { recoveryCoordinator.archiveHlsFallbackUrl() },
        looksLikeDecoderFailure = decodeRescue::looksLikeDecoderFailure,
        hardwareCannotDecodeCurrent = decodeRescue::hardwareCannotDecodeCurrent,
        tryArchiveSoftwareRescue = decodeRescue::tryArchiveSoftwareRescue,
        tryDecodeRescue = decodeRescue::tryDecodeRescue,
        fallbackToExoVod = { err, stuck -> engineSwitch.fallbackToExoVod(err, stuck) },
        vodErrorMessage = decodeRescue::vodErrorMessage,
        decodeFailureMessage = decodeRescue::decodeFailureMessage,
        mediaSpec = state::mediaSpec,
        hardReset = coreSession::hardReset,
        triggerHardReset = { recoveryCoordinator.triggerHardReset() },
        showLiveOpenFailure = { recoveryCoordinator.showLiveOpenFailure() },
        noteNeedsTolerantDemux = { url, why -> recoveryCoordinator.noteNeedsTolerantDemux(url, why) },
        reloadLive = { url, resetRetries -> loadPipeline.reloadLive(url, resetRetries) },
        loadUrl = { url, meta, isLive, startPositionMs, resetRetries, isArchive ->
            loadPipeline.loadUrl(url, meta, isLive, startPositionMs, resetRetries = resetRetries, isArchive = isArchive)
        },
        mpvAsync = coreSession::mpvAsync,
        stopWithStopClassification = { reason -> with(coreSession) { stopWithStopClassification(reason) } },
    )

    val recoveryCoordinator: MpvRecoveryCoordinator = MpvRecoveryCoordinator(
        context = context,
        scope = scope,
        connectivity = connectivity,
        diagnostics = diagnostics,
        settingsBinder = settingsBinder,
        decodeRescue = decodeRescue,
        queue = queue,
        isPlaying = state.isPlaying,
        position = state.position,
        duration = state.duration,
        buffering = state.buffering,
        error = state.error,
        errorInfo = state.errorInfo,
        playbackStarted = state.playbackStarted,
        queueEnded = state.queueEnded,
        archiveEnded = state.archiveEnded,
        stopsAtItemEnd = state.stopsAtItemEnd,
        stoppedAtItemEnd = state.stoppedAtItemEnd,
        isLiveContent = { state.isLiveContent },
        currentUrl = { state.currentUrl },
        currentUserAgent = { state.currentUserAgent },
        setCurrentUserAgent = { state.currentUserAgent = it },
        loadGeneration = { state.loadGeneration },
        load = { state.load },
        item = { state.item },
        isResolvingQueue = { state.resolvingQueueGeneration == state.queueLoadGeneration },
        currentMetaSnapshot = state::currentMetaSnapshot,
        mediaSpec = state::mediaSpec,
        saveLocalPosition = localFiles::saveLocalPosition,
        scheduleEofGrace = watchdogs::scheduleEofGrace,
        cancelVideoCheck = watchdogs::cancelVideoCheck,
        fallbackToExoVod = { err, stuck -> engineSwitch.fallbackToExoVod(err, stuck) },
        hardReset = coreSession::hardReset,
        loadUrl = { url, meta, isLive, startPositionMs, resetRetries ->
            loadPipeline.loadUrl(url, meta, isLive, startPositionMs, resetRetries = resetRetries)
        },
        reload = { url, isLive, resetRetries -> loadPipeline.reload(url, isLive, resetRetries) },
        reloadLive = { url, resetRetries -> loadPipeline.reloadLive(url, resetRetries) },
        stop = { transportControls.stop() },
        next = queue::next,
    )

    val postOpenChecks: MpvPostOpenChecks = MpvPostOpenChecks(
        context = context,
        scope = scope,
        settingsBinder = settingsBinder,
        mpvStreamInfo = mpvStreamInfo,
        toastRenderer = toastRenderer,
        directRender = state.directRender,
        isPlaying = state.isPlaying,
        position = state.position,
        buffering = state.buffering,
        error = state.error,
        videoFps = state.videoFps,
        isLiveContent = { state.isLiveContent },
        currentUrl = { state.currentUrl },
        loadGeneration = { state.loadGeneration },
        bumpLoadGeneration = { state.loadGeneration++ },
        load = { state.load },
        item = { state.item },
        exoActive = { exoHandoff.exoActive },
        videoChainFailed = { state.videoChainFailed },
        mpvLoadCount = { state.mpvLoadCount },
        usedFreshSurface = { state.usedFreshSurface },
        currentMetaSnapshot = state::currentMetaSnapshot,
        androidDisplayHz = { transportControls.androidDisplayHz() },
        resolutionLabel = state::resolutionLabel,
        hardwareCannotDecodeCurrent = decodeRescue::hardwareCannotDecodeCurrent,
        tryArchiveSoftwareRescue = decodeRescue::tryArchiveSoftwareRescue,
        trySoftwareRescue = decodeRescue::trySoftwareRescue,
        tryDecodeRescue = decodeRescue::tryDecodeRescue,
        fallbackToExoVod = { err, stuck -> engineSwitch.fallbackToExoVod(err, stuck) },
        vodErrorMessage = decodeRescue::vodErrorMessage,
        maxRetries = { MpvFailurePolicy.maxRetries(state.isLiveContent) },
        backoffMs = MpvFailurePolicy::backoffMs,
        toast = { transportControls.toast(it) },
        cancelErrorCheck = { watchdogs.cancelErrorCheck() },
        clearPendingUrl = { state.pendingUrl = null },
        resetConsecutiveHardResets = recoveryCoordinator::resetConsecutiveHardResets,
        loadUrl = { url, meta, isLive, startPositionMs, resetRetries ->
            loadPipeline.loadUrl(url, meta, isLive, startPositionMs, resetRetries = resetRetries)
        },
        mpvAsync = coreSession::mpvAsync,
        stopWithStopClassification = { reason -> with(coreSession) { stopWithStopClassification(reason) } },
    )

    val coreObservers: MpvCoreObservers = MpvCoreObservers(
        session = coreSession,
        trackManager = trackManager,
        watchdogs = watchdogs,
        mpvLiveProbes = mpvLiveProbes,
        load = { state.load },
        item = { state.item },
        videoChainFailed = { state.videoChainFailed },
        isLiveContent = { state.isLiveContent },
        loadGeneration = { state.loadGeneration },
        exoActive = { exoHandoff.exoActive },
        onMain = ::onMain,
        onSubTextCleared = { state.subText.value = null },
        onPropertyLong = { property, value -> eventRouter.onProperty(property, value) },
        onPropertyBoolean = { property, value -> eventRouter.onProperty(property, value) },
        onPropertyString = { property, value -> eventRouter.onProperty(property, value) },
        onPropertyDouble = { property, value -> eventRouter.onProperty(property, value) },
        onFileLoaded = { gen, opened -> eventRouter.onFileLoaded(gen, opened) },
        onEndFile = recoveryCoordinator::onEndFile,
        onPlaybackRestart = { transportControls.onPreviewSeekRendered() },
    )

    val exoBridge: VodExoBridge = VodExoBridge(
        scope = scope,
        isPlaying = state.isPlaying,
        buffering = state.buffering,
        error = state.error,
        position = state.position,
        duration = state.duration,
        bufferedMs = state.bufferedMs,
        currentMeta = state.currentMeta,
        videoRes = state.videoRes,
        videoFps = state.videoFps,
        audioCount = state.audioCount,
        subCount = state.subCount,
        audioOnly = state.audioOnly,
        audioOnlyMedia = state.audioOnlyMedia,
        audioTrackList = trackManager.audioTrackList,
        subTrackList = trackManager.subTrackList,
        load = { state.load },
        item = { state.item },
        isLiveContent = { state.isLiveContent },
        loadGeneration = { state.loadGeneration },
        exoActive = { exoHandoff.exoActive },
        itemEngineAllowsHandover = { settingsBinder.itemEngine.allowsHandover },
        mpvFailureBeforeFallback = { exoHandoff.mpvFailureBeforeFallback },
        activeLocalFile = { localFiles.activeLocalFile.value },
        markLocalExoStarted = { localFiles.localExoStarted = true },
        setLastVideoHeightPx = { state.lastVideoHeightPx = it },
        resetConsecutiveHardResets = recoveryCoordinator::resetConsecutiveHardResets,
        updateAspect = { eventRouter.updateAspect() },
        resolutionLabel = state::resolutionLabel,
        updateStreamChips = mpvStreamInfo::updateStreamChips,
        setFreezeFrame = { exoHandoff.setFreezeFrame(it) },
        onVodFileLoaded = { trackManager.onVodFileLoaded?.invoke() },
        applyRememberedTracks = trackManager::applyRememberedTracks,
        onExoVideoQualities = trackManager::onExoVideoQualities,
        emitPositionDuration = { exoHandoff.exoEngine?.emitPositionDuration() },
        deactivateExo = { exoHandoff.deactivateExo() },
        fallbackToMpvVod = { engineSwitch.fallbackToMpvVod(it) },
        revertToMpv = { exoHandoff.revertToMpv(error = it) },
        advanceAfterNaturalEnd = recoveryCoordinator::advanceAfterNaturalEnd,
    )

    val exoHandoff: VodExoHandoff = VodExoHandoff(
        context = context,
        streamingHttp = streamingHttp,
        scope = scope,
        settingsBinder = settingsBinder,
        trackManager = trackManager,
        localFiles = localFiles,
        exoBridge = exoBridge,
        toastRenderer = toastRenderer,
        directRender = state.directRender,
        position = state.position,
        buffering = state.buffering,
        error = state.error,
        volume = state.volume,
        audioOnly = state.audioOnly,
        engineChip = state.engineChip,
        subText = state.subText,
        surfaceResetToken = state.surfaceResetToken,
        isLiveContent = { state.isLiveContent },
        currentUrl = { state.currentUrl },
        loadGeneration = { state.loadGeneration },
        bumpLoadGeneration = { state.loadGeneration++ },
        load = { state.load },
        item = { state.item },
        currentUserAgent = { state.currentUserAgent },
        currentHeaders = { state.currentHeaders },
        currentDrm = { state.currentDrm },
        currentManifestType = { state.currentManifestType },
        attachedSurface = { state.attachedSurface },
        surfaceWidth = { state.surfaceW },
        surfaceHeight = { state.surfaceH },
        playerBudget = { coreSession.playerBudget },
        setPlayerBudget = { coreSession.playerBudget = it },
        setPendingUrl = { state.pendingUrl = it },
        setForceSurfaceResetNextLoad = { state.forceSurfaceResetNextLoad = it },
        currentMetaSnapshot = state::currentMetaSnapshot,
        cancelErrorAndVideoChecks = watchdogs::cancelErrorAndVideoChecks,
        toast = { transportControls.toast(it) },
        loadUrl = { url, meta, isLive, startPositionMs, resetRetries ->
            loadPipeline.loadUrl(url, meta, isLive, startPositionMs, resetRetries = resetRetries)
        },
        mpvAsync = coreSession::mpvAsync,
        stopWithStopClassification = { reason -> with(coreSession) { stopWithStopClassification(reason) } },
        setMpvHasSurface = { coreSession.mpvHasSurface = it },
        reattachMpvSurface = coreSession::reattachMpvSurface,
        onPreviewSeekReady = { transportControls.onPreviewSeekRendered() },
        onAbortSeekPreview = { transportControls.abortSeekPreview() },
    )

    val engineSwitch: VodEngineSwitch = VodEngineSwitch(
        scope = scope,
        vodEngineStore = vodEngineStore,
        settingsBinder = settingsBinder,
        trackManager = trackManager,
        position = state.position,
        buffering = state.buffering,
        error = state.error,
        surfaceResetToken = state.surfaceResetToken,
        isLiveContent = { state.isLiveContent },
        currentUrl = { state.currentUrl },
        currentContentKey = { state.currentContentKey },
        loadGeneration = { state.loadGeneration },
        bumpLoadGeneration = { state.loadGeneration++ },
        load = { state.load },
        item = { state.item },
        exoActive = { exoHandoff.exoActive },
        setMpvFailureBeforeFallback = { exoHandoff.mpvFailureBeforeFallback = it },
        attachedSurface = { state.attachedSurface },
        setPendingUrl = { state.pendingUrl = it },
        setForceSurfaceResetNextLoad = { state.forceSurfaceResetNextLoad = it },
        currentMetaSnapshot = state::currentMetaSnapshot,
        audioCodecSafeForExo = exoHandoff::audioCodecSafeForExo,
        cancelErrorAndVideoChecks = watchdogs::cancelErrorAndVideoChecks,
        hardReset = coreSession::hardReset,
        startExo = exoHandoff::startExo,
        deactivateExo = exoHandoff::deactivateExo,
        loadUrl = { url, meta, isLive, startPositionMs, resetRetries, isArchive ->
            loadPipeline.loadUrl(url, meta, isLive, startPositionMs, resetRetries = resetRetries, isArchive = isArchive)
        },
        mpvAsync = coreSession::mpvAsync,
        stopWithStopClassification = { reason -> with(coreSession) { stopWithStopClassification(reason) } },
        setMpvHasSurface = { coreSession.mpvHasSurface = it },
        context = context,
        lastExoFailure = { exoHandoff.exoEngine?.lastFailureContext },
    )

    val eventRouter: MpvEventRouter = MpvEventRouter(
        scope = scope,
        state = state,
        coreSession = coreSession,
        settingsBinder = settingsBinder,
        trackManager = trackManager,
        watchdogs = watchdogs,
        postOpenChecks = postOpenChecks,
        mpvLiveProbes = mpvLiveProbes,
        mpvStreamInfo = mpvStreamInfo,
        exoActive = { exoHandoff.exoActive },
        reloadCurrentInPlace = { loadPipeline.reloadCurrentInPlace() },
        setZoomMode = { transportControls.setZoomMode(it) },
        onPreviewSeekRendered = { transportControls.onPreviewSeekRendered() },
    )

    val transportControls: PlayerTransportControls = PlayerTransportControls(
        context = context,
        scope = scope,
        playbackPrefs = playbackPrefs,
        state = state,
        queue = queue,
        localFiles = localFiles,
        coreSession = coreSession,
        settingsBinder = settingsBinder,
        watchdogs = watchdogs,
        exoBridge = exoBridge,
        exoHandoff = exoHandoff,
        loadPipeline = { loadPipeline },
    )

    val loadPipeline: MpvLoadPipeline = MpvLoadPipeline(
        scope = scope,
        diagnostics = diagnostics,
        vodEngineStore = vodEngineStore,
        toastRenderer = toastRenderer,
        state = state,
        queue = queue,
        localFiles = localFiles,
        coreSession = coreSession,
        settingsBinder = settingsBinder,
        trackManager = trackManager,
        watchdogs = watchdogs,
        recoveryCoordinator = recoveryCoordinator,
        exoHandoff = exoHandoff,
        transport = transportControls,
    )

    fun startCollectors() {
        // ExoPlayer keeps Wi-Fi and the CPU awake itself (WAKE_MODE_NETWORK); mpv has no such mode,
        // so with the screen off a film on mpv stalled where the same film on ExoPlayer played on.
        combine(
            state.isPlaying,
            exoBridge.exoActiveState,
            state.error,
            settingsBinder.playbackSettings.field { it.backgroundPlayback },
        ) { playing, exo, error, background ->
            playing && !exo && error == null && background
        }.distinctUntilChanged().onEach(coreSession::holdPlaybackLocks).launchIn(scope)
        settingsBinder.startCollectors()
    }
}
