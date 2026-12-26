package tv.own.owntv.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.settings.PlayerRemoteOptions
import tv.own.owntv.features.shell.host.LocalShowChannelNumbers
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.components.mono.player.MonoNextEpisodeCard
import tv.own.owntv.ui.components.mono.player.MonoNextEpisodeNotice
import tv.own.owntv.ui.components.mono.player.SubtitleStylePanel
import tv.own.owntv.ui.components.mono.player.nextEpisodeContent
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.VideoChrome

/** Clearance above the frameless bottom timeline + action row + peek strip so Skip Pill never touches controls. */
private val SKIP_PILL_BOTTOM = 168.dp

/** Stall threshold before showing the "Reconnecting…" message under the spinner. */
private const val RECONNECT_NOTICE_AFTER_MS = 10_000L

private class Lookup(val start: tv.own.owntv.core.live.CatchupProgrammeStart?)

@Composable
internal fun BoxScope.HudTopStartOsd(
    player: PlaybackEngine,
    liveFailure: LiveFailure?,
    error: PlaybackFailure?,
    errorReason: PlayerFailureReason?,
    tuned: DirectTuneChannelInfo?,
    zapChannel: DirectTuneChannelInfo?,
    remoteOptions: PlayerRemoteOptions,
    canZap: Boolean,
    retryFocus: FocusRequester,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    controlsVisible: Boolean,
    isLive: Boolean,
    showFlash: Boolean,
    zapGuide: (@Composable () -> Unit)?,
    tuneOsd: TuneOsd?,
) {
    if (liveFailure != null) {
        val named = tuned?.takeIf { it.name != zapChannel?.name } ?: zapChannel
        LiveFailureMessage(
            liveFailure, rememberFailedChannel(player, named), LiveFailurePolicy.zapKeys(remoteOptions, canZap), retryFocus,
            onRetry = onRetry, onClose = onBack,
        )
    } else if (error != null) {
        VodFailureMessage(player, error, errorReason, retryFocus, onRetry = onRetry, onClose = onBack)
    }
    val spacing = MonoThemeTokens.spacing
    Column(
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(start = spacing.tvSafeHorizontal, top = spacing.tvSafeVertical),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (liveFailure == null && isLive && (tuned != null || (showFlash && !controlsVisible))) {
            val named = tuned ?: zapChannel
            if (named != null) {
                val number = if (LocalShowChannelNumbers.current) named.number else null
                ChannelOsdCard(
                    title = named.name,
                    subtitle = number?.let { stringResource(R.string.player_channel_number, it) },
                    logoUrl = named.logoUrl,
                    guide = zapGuide,
                )
            } else {
                ChannelCard(player, guide = zapGuide)
            }
        }
        when (tuneOsd) {
            is TuneOsd.Entry -> ChannelNumberCard(tuneOsd.digits)
            is TuneOsd.Message -> ChannelNumberCard(tuneOsd.digits, error = tuneOsd.text)
            is TuneOsd.Tuned, null -> Unit
        }
    }
}

@Composable
internal fun BoxScope.HudNextEpisodeOverlays(
    currentSeason: Int?,
    nextUp: MediaMeta?,
    controlsVisible: Boolean,
    showNextCard: Boolean,
    showNextNotice: Boolean,
    dialog: HudDialog,
    inert: Boolean,
    autoPlayNext: Boolean,
    msToAdvance: () -> Long,
    nextFocus: FocusRequester,
    upNext: UpNext,
    activeSkip: ActiveSkip?,
    showSkipPill: Boolean,
    skipFocus: FocusRequester,
    onPlayNow: () -> Unit,
    onStay: () -> Unit,
    onSkip: () -> Unit,
    onShowControls: () -> Unit,
) {
    val nextContent = remember(nextUp, currentSeason) { nextEpisodeContent(nextUp, currentSeason) }
    val spacing = MonoThemeTokens.spacing
    val nextCardBottom = if (controlsVisible) SKIP_PILL_BOTTOM else spacing.tvSafeVertical
    if (showNextCard) {
        BackHandler(enabled = dialog == HudDialog.NONE && !inert) { onStay() }
        MonoNextEpisodeCard(
            next = nextContent,
            seconds = if (autoPlayNext) ({ ((msToAdvance() + 999L) / 1000L).toInt().coerceIn(0, 30) }) else null,
            playFocus = nextFocus,
            onPlayNow = onPlayNow,
            onStay = onStay,
            atCredits = upNext.coreAdvances,
            bottom = nextCardBottom,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
    if (showNextNotice) {
        MonoNextEpisodeNotice(nextContent, nextCardBottom, Modifier.align(Alignment.BottomCenter))
    }
    activeSkip?.let { a ->
        if (showSkipPill) {
            SkipPill(
                action = a.action,
                focus = skipFocus,
                onSkip = onSkip,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = spacing.tvSafeHorizontal, bottom = if (controlsVisible) SKIP_PILL_BOTTOM else spacing.tvSafeVertical)
                    .onKeyEvent { e ->
                        if (!controlsVisible && e.type == KeyEventType.KeyDown && e.key != Key.Back && !isPlayerOkKey(e.key)) {
                            onShowControls()
                            true
                        } else false
                    },
            )
        }
    }
}

@Composable
internal fun BoxScope.HudBufferingOverlay(
    hasError: Boolean,
    buffering: Boolean,
    stalledSinceMs: Long?,
    providerBackOff: ProviderBackOff?,
) {
    if (hasError || !buffering) return
    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
        OwnTVSpinner(sizeDp = 56)
        if (providerBackOff == null && stalledSinceMs != null) {
            val showNotice by produceState(false, stalledSinceMs) {
                delay(RECONNECT_NOTICE_AFTER_MS - (android.os.SystemClock.elapsedRealtime() - stalledSinceMs))
                value = true
            }
            if (showNotice) {
                Spacer(Modifier.height(14.dp))
                MonoText(
                    text = stringResource(R.string.player_reconnecting),
                    style = MonoThemeTokens.typography.body,
                    color = VideoChrome.Ink.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(0.7f),
                )
            }
        }
        providerBackOff?.let { wait ->
            Spacer(Modifier.height(14.dp))
            MonoText(
                text = stringResource(
                    R.string.player_provider_retry_after,
                    wait.httpCode,
                    wait.message ?: stringResource(R.string.player_provider_busy),
                    wait.secondsLeft,
                ).westernDigits(),
                style = MonoThemeTokens.typography.body,
                color = VideoChrome.Ink.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(0.7f),
            )
        }
    }
}

@Composable
internal fun HudDialogHost(
    dialog: HudDialog,
    player: PlaybackEngine,
    moreArgs: MorePanelArgs,
    audioDelayMs: Int,
    tunneled: Boolean,
    audioDelayRemembered: Boolean,
    speed: Double,
    zoomMode: ZoomMode,
    sources: HudSources?,
    sleepProgrammeEndMs: (() -> Long?)?,
    jumpBackOptions: (() -> List<Int>)?,
    jumpBackWindowSec: (() -> Int)?,
    jumpBackProgrammeStart: (suspend () -> tv.own.owntv.core.live.CatchupProgrammeStart?)?,
    onJumpBack: ((Int) -> Unit)?,
    onSearchSubtitles: (() -> Unit)?,
    onSelectLocalSubtitle: (() -> Unit)?,
    onFindSubtitleInFolder: (() -> Unit)?,
    onSwitchDialog: (HudDialog) -> Unit,
    onDismissDialog: () -> Unit,
) {
    val hasAddSubs = onSearchSubtitles != null || onSelectLocalSubtitle != null || onFindSubtitleInFolder != null
    when (dialog) {
        HudDialog.SUBS -> SubtitlesBottomBar(
            player = player,
            onOpenSubtitleStyle = { onSwitchDialog(HudDialog.SUBTITLE_STYLE) },
            onOpenTimingSync = { onSwitchDialog(HudDialog.TIMING_SYNC) },
            onOpenAddSubtitles = if (hasAddSubs) ({ onSwitchDialog(HudDialog.ADD_SUBS) }) else null,
            onDismiss = onDismissDialog,
        )
        HudDialog.AUDIO -> AudioBottomBar(
            player = player,
            volume = moreArgs.volume,
            audioDelayMs = audioDelayMs,
            tunneled = tunneled,
            onOpenVolume = { onSwitchDialog(HudDialog.VOLUME) },
            onOpenTimingSync = { onSwitchDialog(HudDialog.TIMING_SYNC) },
            onDismiss = onDismissDialog,
        )
        HudDialog.SUBTITLE_STYLE -> SubtitleStylePanel(onBack = { onSwitchDialog(HudDialog.SUBS) })
        HudDialog.TIMING_SYNC -> MonoTimingSyncPanel(
            player = player,
            audioDelayMs = audioDelayMs,
            tunneled = tunneled,
            audioDelayRemembered = audioDelayRemembered,
            onBack = { onSwitchDialog(HudDialog.SUBS) },
        )
        HudDialog.ADD_SUBS -> MonoAddSubtitlesPanel(
            onSearchSubtitles = onSearchSubtitles?.let { open -> { onDismissDialog(); open() } },
            onSelectLocalSubtitle = onSelectLocalSubtitle?.let { open -> { onDismissDialog(); open() } },
            onFindSubtitleInFolder = onFindSubtitleInFolder?.let { open -> { onDismissDialog(); open() } },
            onBack = { onSwitchDialog(HudDialog.SUBS) },
        )
        HudDialog.MORE -> PlayerMorePanel(moreArgs)
        HudDialog.SPEED -> MonoSpeedPanel(current = speed, onSelect = { player.setSpeed(it); onDismissDialog() }, onBack = onDismissDialog)
        HudDialog.ZOOM -> MonoZoomPanel(current = zoomMode, onSelect = { player.setZoomModeByUser(it); onDismissDialog() }, onBack = onDismissDialog)
        HudDialog.QUALITY -> {
            val heights = remember { player.videoQualities.value }
            val pick by player.videoQualityPick.collectAsStateWithLifecycle()
            MonoQualityPanel(heights, pick, onSelect = { player.selectVideoQuality(it); onDismissDialog() }, onBack = onDismissDialog)
        }
        HudDialog.VOLUME -> MonoVolumePanel(player, onBack = onDismissDialog)
        HudDialog.SOURCES -> sources?.let { MonoSourcesPanel(it, onBack = onDismissDialog) } ?: onDismissDialog()
        HudDialog.SLEEP_TIMER -> MonoSleepTimerPanel(
            timer = koinInject(),
            programmeEndMs = remember { sleepProgrammeEndMs?.invoke() },
            onBack = onDismissDialog,
        )
        HudDialog.JUMP_BACK -> JumpBackDialogHost(
            jumpBackOptions = jumpBackOptions,
            jumpBackWindowSec = jumpBackWindowSec,
            jumpBackProgrammeStart = jumpBackProgrammeStart,
            onJumpBack = onJumpBack,
            onDismissDialog = onDismissDialog,
        )
        HudDialog.NONE -> Unit
    }
}

@Composable
private fun JumpBackDialogHost(
    jumpBackOptions: (() -> List<Int>)?,
    jumpBackWindowSec: (() -> Int)?,
    jumpBackProgrammeStart: (suspend () -> tv.own.owntv.core.live.CatchupProgrammeStart?)?,
    onJumpBack: ((Int) -> Unit)?,
    onDismissDialog: () -> Unit,
) {
    val options = remember { jumpBackOptions?.invoke().orEmpty() }
    val windowSec = remember { jumpBackWindowSec?.invoke() ?: 0 }
    val programmeStart by produceState<Lookup?>(null) { value = Lookup(jumpBackProgrammeStart?.invoke()) }
    val start = programmeStart?.start
    when {
        programmeStart == null -> Unit
        options.isEmpty() && start == null -> onDismissDialog()
        else -> tv.own.owntv.features.live.CatchupJumpDialog(
            title = stringResource(R.string.content_catchup_jump),
            offsetsSec = options,
            windowSec = windowSec,
            programmeStart = start,
            onPick = { onDismissDialog(); onJumpBack?.invoke(it) },
            onDismiss = onDismissDialog,
        )
    }
}
