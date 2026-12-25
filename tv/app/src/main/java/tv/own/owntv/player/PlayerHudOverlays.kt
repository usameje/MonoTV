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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.settings.PlayerRemoteOptions
import tv.own.owntv.features.shell.host.LocalShowChannelNumbers
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.components.mono.player.MonoNextEpisodeCard
import tv.own.owntv.ui.components.mono.player.MonoNextEpisodeNotice
import tv.own.owntv.ui.components.mono.player.nextEpisodeContent
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Where the skip button sits: above the controls' dock, so the two never touch. */
private val SKIP_PILL_BOTTOM = 150.dp

/** Re-poll for late-arriving audio/subtitle tracks while the track menu is open and still empty.
 *  20 × 300 ms = 6 s, comfortably past the slowest observed HDR/DTS track report, then it stops. */
private const val TRACK_POLL_MS = 300L
private const val TRACK_POLL_TRIES = 20

/** A stall shorter than this is an ordinary re-buffer and gets the plain spinner. Past it, a line under the
 *  spinner says the stream is reconnecting by itself, so a long outage doesn't look like a hung app.
 *  Counted from the stall, which itself only starts once the buffer (~10s) has run dry. */
private const val RECONNECT_NOTICE_AFTER_MS = 10_000L

/** The guide's answer for "Go back to…"'s first row; held in a box so "answered: no row" differs from "not answered yet". */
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
    // It names the channel itself, so the channel's card is away while it is up.
    if (liveFailure != null) {
        // The tuned channel, while the shell still names the one before.
        val named = tuned?.takeIf { it.name != zapChannel?.name } ?: zapChannel
        LiveFailureMessage(
            liveFailure, rememberFailedChannel(player, named), LiveFailurePolicy.zapKeys(remoteOptions, canZap), retryFocus,
            onRetry = onRetry, onClose = onBack,
        )
    } else if (error != null) {
        VodFailureMessage(player, error, errorReason, retryFocus, onRetry = onRetry, onClose = onBack)
    }
    Column(
        modifier = Modifier.align(Alignment.TopStart)
            .padding(start = 28.dp, top = if (controlsVisible) 92.dp else 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (liveFailure == null && isLive && (tuned != null || (showFlash && !controlsVisible))) {
            // A fresh tune drives the card from the lookup result, not player metadata: the Stalker and
            // mpv paths publish their metadata after an async resolve, which would show the old channel.
            val named = tuned ?: zapChannel
            if (named != null) {
                val number = if (LocalShowChannelNumbers.current) named.number else null
                ChannelOsdCard(title = named.name, subtitle = number?.let { stringResource(R.string.player_channel_number, it) }, logoUrl = named.logoUrl, guide = zapGuide)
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
    // Next-episode countdown card (VOD queue only) — surfaces the automatic advance with Next up /
    // Cancel. Shown independently of the main controls so it appears even after they auto-hide.
    val nextContent = remember(nextUp) { nextEpisodeContent(nextUp) }
    val nextCardBottom = if (controlsVisible) SKIP_PILL_BOTTOM else MonoThemeTokens.spacing.tvSafeVertical
    if (showNextCard) {
        // Back means "stay here", like the second button; the next Back leaves the player.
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
    // The skip button sits where the next-episode card does, which never shows at the same time.
    activeSkip?.let { a ->
        if (showSkipPill) {
            SkipPill(
                action = a.action,
                focus = skipFocus,
                onSkip = onSkip,
                // With the controls hidden the button holds focus; any key but OK and Back still
                // brings the controls up, as it would without the button.
                // Clear of the controls' dock, which reaches higher than the next-episode card's spot.
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 28.dp, bottom = SKIP_PILL_BOTTOM)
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
    // Status overlay (always shown).
    when {
        hasError -> Unit // its message is drawn above
        // A provider wait looks like loading, because that is what it is: the channel is queued behind
        // the panel's own countdown and the engine re-asks by itself. The line under the spinner says
        // why nothing is happening yet, so nobody reaches for Retry (or thinks the channel is dead).
        buffering -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            OwnTVSpinner(sizeDp = 56)
            val stalledSince = stalledSinceMs
            if (providerBackOff == null && stalledSince != null) {
                val showNotice by produceState(false, stalledSince) {
                    delay(RECONNECT_NOTICE_AFTER_MS - (android.os.SystemClock.elapsedRealtime() - stalledSince))
                    value = true
                }
                if (showNotice) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        stringResource(R.string.player_reconnecting),
                        style = tv.own.owntv.ui.theme.stageText(25, 400),
                        color = Color.White.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(0.7f),
                    )
                }
            }
            providerBackOff?.let { wait ->
                Spacer(Modifier.height(14.dp))
                Text(
                    stringResource(
                        R.string.player_provider_retry_after,
                        wait.httpCode,
                        wait.message ?: stringResource(R.string.player_provider_busy),
                        wait.secondsLeft,
                    ),
                    style = tv.own.owntv.ui.theme.stageText(25, 400),
                    color = Color.White.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(0.7f),
                )
            }
        }
    }
}

@Composable
internal fun HudDialogHost(
    dialog: HudDialog,
    player: PlaybackEngine,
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
    onDismissDialog: () -> Unit,
) {
    when (dialog) {
        // Track lists are SNAPSHOT once when the dialog opens (re-polled only while still empty —
        // heavy HDR/DTS streams report their tracks late). Reading player.xxxTracks() directly in
        // composition handed the dialog a fresh list on every HUD recomposition, endlessly rebuilding
        // the rows and losing/yanking D-pad focus.
        //
        // The re-poll is BOUNDED: a stream that genuinely has no such track (most radio channels have
        // no subtitles) would otherwise wake the CPU every 300 ms for as long as the menu stays open.
        // Tracks that arrive later than TRACK_POLL_TRIES × 300 ms have never been observed.
        HudDialog.AUDIO -> {
            var audioTracks by remember { mutableStateOf(player.audioTracks()) }
            LaunchedEffect(Unit) {
                repeat(TRACK_POLL_TRIES) {
                    if (audioTracks.isNotEmpty()) return@LaunchedEffect
                    delay(TRACK_POLL_MS)
                    audioTracks = player.audioTracks()
                }
            }
            TrackDialog(
                stringResource(R.string.player_audio_track), audioTracks,
                onSelect = { player.selectAudio(it.mpvId); onDismissDialog() }, onOff = null,
                onDismiss = onDismissDialog,
                // A/V-sync nudge wherever the engine can actually shift audio: mpv, VOD *and* live (a live
                // stream can arrive with the provider's own drift baked in), on mpv and ExoPlayer alike.
                audioDelayMs = audioDelayMs,
                audioDelayTunneled = tunneled,
                onAdjustAudioDelay = if (!tunneled && player.audioDelayAvailable()) ({ d -> player.adjustAudioDelay(d) }) else null,
                audioDelayRemembered = audioDelayRemembered,
                onToggleRememberAudioDelay = if (!tunneled && player.audioDelayAvailable()) ({ player.toggleRememberAudioDelay() }) else null,
            )
        }
        HudDialog.SUBS -> {
            var subTracks by remember { mutableStateOf(player.textTracks()) }
            LaunchedEffect(Unit) {
                repeat(TRACK_POLL_TRIES) {
                    if (subTracks.isNotEmpty()) return@LaunchedEffect
                    delay(TRACK_POLL_MS)
                    subTracks = player.textTracks()
                }
            }
            val subDelay by player.subDelayMs.collectAsStateWithLifecycle()
            TrackDialog(
                stringResource(R.string.player_subtitles), subTracks,
                onSelect = { player.selectSubtitle(it.mpvId); onDismissDialog() },
                onOff = { player.disableSubtitles(); onDismissDialog() },
                onDismiss = onDismissDialog,
                onSearchSubtitles = onSearchSubtitles?.let { open -> { onDismissDialog(); open() } },
                onSelectLocalSubtitle = onSelectLocalSubtitle?.let { open -> { onDismissDialog(); open() } },
                onFindSubtitleInFolder = onFindSubtitleInFolder?.let { open -> { onDismissDialog(); open() } },
                // Subtitle timing: only when adjustment applies to the ACTIVE subtitle on the
                // current engine (any mpv text sub; external side-loads on ExoPlayer).
                subDelayMs = subDelay,
                onAdjustSubDelay = if (player.subtitleTimingAvailable()) player::adjustSubtitleDelay else null,
                onResetSubDelay = player::resetSubtitleDelay,
            )
        }
        HudDialog.SPEED -> SpeedDialog(current = speed, onSelect = { player.setSpeed(it); onDismissDialog() }, onDismiss = onDismissDialog)
        HudDialog.ZOOM -> ZoomDialog(current = zoomMode, onSelect = { player.setZoomModeByUser(it); onDismissDialog() }, onDismiss = onDismissDialog)
        HudDialog.QUALITY -> {
            // Snapshot as it opens, like the track lists above: a live list would rebuild the rows.
            val heights = remember { player.videoQualities.value }
            val pick by player.videoQualityPick.collectAsStateWithLifecycle()
            QualityDialog(heights, pick, onSelect = { player.selectVideoQuality(it); onDismissDialog() }, onDismiss = onDismissDialog)
        }
        HudDialog.VOLUME -> VolumeDialog(player, onDismiss = onDismissDialog)
        HudDialog.SOURCES -> sources?.let { s ->
            SourcesDialog(s, onDismiss = onDismissDialog)
        } ?: run { onDismissDialog() }
        HudDialog.SLEEP_TIMER -> SleepTimerDialog(
            timer = org.koin.compose.koinInject(),
            programmeEndMs = remember { sleepProgrammeEndMs?.invoke() },
            onDismiss = onDismissDialog,
        )
        // "Go back to…". The options are read here, as the list opens, so the clock times shown are
        // relative to the moment the user asked rather than to when the HUD was first composed.
        HudDialog.JUMP_BACK -> {
            val options = remember { jumpBackOptions?.invoke().orEmpty() }
            val windowSec = remember { jumpBackWindowSec?.invoke() ?: 0 }
            // The list waits for the guide's answer (bounded in core), so the first focus lands on the
            // "Start of …" row when there is one instead of moving there after the user has started to scroll.
            val programmeStart by produceState<Lookup?>(null) {
                value = Lookup(jumpBackProgrammeStart?.invoke())
            }
            val start = programmeStart?.start
            when {
                programmeStart == null -> Unit // still waiting for the guide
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
        HudDialog.NONE -> Unit
    }
}
