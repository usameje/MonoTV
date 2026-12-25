package tv.own.owntv.player

import tv.own.owntv.features.shell.host.LocalShowChannelNumbers
import tv.own.owntv.ui.theme.hudShade
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.settings.PlayerRemoteOptions
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.components.mono.player.MonoNextEpisodeCard
import tv.own.owntv.ui.components.mono.player.MonoNextEpisodeNotice
import tv.own.owntv.ui.components.mono.player.nextEpisodeContent
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.gradientWash

/**
 * The full-screen player HUD. This file owns the HUD's STATE — visibility, direct tune, the dialog the
 * user has open, the zap/engine flashes — and composes the pieces that draw it. Those pieces live in
 * sibling files: [PlayerHudChrome] (top bar, OSD cards, transport, bottom bar), [PlayerHudControls]
 * (buttons, seek bars, shared formatters) and [PlayerHudDialogs] (every dialog the HUD opens).
 */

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

internal enum class HudDialog { NONE, AUDIO, SUBS, SPEED, ZOOM, QUALITY, VOLUME, JUMP_BACK, SLEEP_TIMER, SOURCES }

/**
 * "Sources": the other versions of the live channel playing ([tv.own.owntv.core.live.ChannelVersions]).
 * [load] is read as the list opens, never on a zap; [playingId] marks the one on screen; [onPick]
 * tunes the pick through Live TV's normal tune.
 */
class HudSources(
    val load: suspend () -> List<tv.own.owntv.core.live.ChannelVersion>,
    val playingId: Long,
    val onPick: (tv.own.owntv.core.database.entity.ChannelEntity) -> Unit,
)

/** The guide's answer for "Go back to…"'s first row; held in a box so "answered: no row" differs from "not answered yet". */
private class Lookup(val start: tv.own.owntv.core.live.CatchupProgrammeStart?)

@Composable
fun PlayerHud(
    player: PlaybackEngine,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onPip: (() -> Unit)? = null,
    // Switch to audio-only mode (stops video decode, surfaces the top-bar now-playing bar). Null hides it.
    onAudioMode: (() -> Unit)? = null,
    // Live only, and only when Multiview is switched on in Settings: turn this channel into tile 1 of
    // the grid. Null hides the button entirely — the feature is opt-in, like the record button.
    onMultiview: (() -> Unit)? = null,
    // Live only, and only once "Record what I'm watching" is switched on in Settings: record the
    // channel already playing, over the connection already open. Null hides the button entirely —
    // the feature does not exist until the user has accepted the one-connection trade-off.
    onRecordThis: (() -> Unit)? = null,
    /** True while that recording is running, so the button can say Stop instead of Record. */
    recordingThis: Boolean = false,
    // True while the shell draws an overlay ABOVE the HUD (e.g. the channel-list overlay). The HUD goes
    // inert: its auto-hide timer pauses and — crucially — it makes no focus requests, so it can't yank
    // D-pad focus off the overlay. The existing dialog guard below covers only the HUD's OWN dialogs;
    // shell-level overlays need this flag. Default false = no behavior change for other callers.
    inert: Boolean = false,
    onChannelUp: (() -> Unit)? = null,
    onChannelDown: (() -> Unit)? = null,
    // Live: open the channel-list overlay (Left while the controls are hidden). Null = not a live channel.
    onOpenChannelList: (() -> Unit)? = null,
    // Live: open the watch-history list (Right while the controls are hidden) — jump straight back to a
    // recent channel without leaving full-screen. Null = not a live channel.
    onOpenHistoryList: (() -> Unit)? = null,
    // Live rewind / timeshift (catch-up channels). onRewindLive non-null = this live channel can rewind;
    // timeshiftOffsetSec non-null = currently watching that many seconds behind the live edge.
    onRewindLive: (() -> Unit)? = null,
    onForwardLive: (() -> Unit)? = null,
    onGoToLive: (() -> Unit)? = null,
    onScrubLive: ((Int) -> Unit)? = null, // timeline scrub: +sec = back, −sec = toward live
    // The playing channel's guide, for the timeline's programme ticks and the scrub bubble's name.
    liveProgrammes: List<LiveProgramme> = emptyList(),
    /** The saved copy's holes, for the rewind bar. */
    liveGaps: () -> List<LongRange> = { emptyList() },
    // "Go back to…": aim at a point in the archive instead of nudging toward it with rewind. Null =
    // not a catch-up channel. [jumpBackOptions] is read when the list opens so its clock times are
    // computed against the moment the user asked, not the moment the HUD was composed.
    jumpBackOptions: (() -> List<Int>)? = null,
    onJumpBack: ((Int) -> Unit)? = null,
    // When set, the catch-up button tries the channel's archive page (days and programmes) first; it returns
    // false when the channel has no guide, and the button then opens the "Go back to…" list.
    onOpenArchive: (suspend () -> Boolean)? = null,
    // Whether the catch-up button is labelled and acts as the Archive page.
    catchupOpensArchive: Boolean = false,
    // Back to the channel watched before this one. Null hides the button (no previous channel yet).
    onPreviousChannel: (() -> Unit)? = null,
    // Archive depth of the current channel, for the exact-time picker's day/HH:MM bounds.
    jumpBackWindowSec: (() -> Int)? = null,
    // The start of the programme on air, from the guide, offered first in "Go back to…". Looked up as
    // the list opens; null (or a null answer) = no such row.
    jumpBackProgrammeStart: (suspend () -> tv.own.owntv.core.live.CatchupProgrammeStart?)? = null,
    // Read as a lambda, not a value: the offset ticks once a second, and taking it as a plain Int?
    // made the shell (the caller) recompose on every tick just to hand it over. Invoked below, so the
    // per-second read lands in the HUD's own scope, which already recomposes with the position clock.
    timeshiftOffsetSec: (() -> Int?)? = null,
    // Direct tune: enter a provider channel number to switch channels. Null = disabled (not live / no channel).
    onTuneToNumber: (suspend (Int) -> DirectTuneResult)? = null,
    // Channel identity key for direct tune: changing this cancels any in-flight submission.
    directTuneContextKey: Long = 0L,
    remoteOptions: PlayerRemoteOptions = PlayerRemoteOptions(), // Settings › Remote shortcuts › Player buttons
    // Live "compatibility mode": pin this channel to the mpv engine (fixes UHD artifacts / undecodable
    // streams ExoPlayer can't handle). null = not a live channel; true = currently pinned to mpv.
    compatMode: Boolean? = null,
    onToggleCompatMode: (() -> Unit)? = null,
    onRetry: () -> Unit = { player.retry() },
    // VOD engine toggle: switch THIS movie/episode between mpv and ExoPlayer (e.g. to reach tracks only
    // one engine exposes, or to try the other engine on a problem file). null = not a VOD;
    // true = currently playing on ExoPlayer.
    vodOnExo: Boolean? = null,
    onToggleVodEngine: (() -> Unit)? = null,
    // Movie/episode only: open the OpenSubtitles search from the Subtitles dialog.
    // Null for Live TV and when there's no current-item context, which hides the ADD SUBTITLES row.
    onSearchSubtitles: (() -> Unit)? = null,
    // Movie/episode only: pick a local subtitle file — no account needed, same gating.
    onSelectLocalSubtitle: (() -> Unit)? = null,
    // Movie/episode only: the subtitle files in the chosen folder, same gating.
    onFindSubtitleInFolder: (() -> Unit)? = null,
    // Favorite toggle for the CURRENT item (live channel / movie / series). Null hides the button
    // (no item context). [favorite] = current state — fills the star teal when true.
    favorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    // Live guide card (Before / Now playing / Next for the playing channel) — supplied by the shell
    // (the EPG data lives in LiveViewModel, not the player). Rendered on the right edge whenever the
    // controls are visible, like the top-bar channel card; informational only, never focusable.
    liveEpgCard: (@Composable () -> Unit)? = null,
    // Now/next lines for the channel-change banner (the playing channel's guide). Null = name only.
    zapGuide: (@Composable () -> Unit)? = null,
    // The channel a CH+/- step moved to. The banner names it at once; the engine's metadata still
    // names the previous channel until the new stream opens, next to [zapGuide]'s new programme.
    zapChannel: DirectTuneChannelInfo? = null,
    // Live: the channel gone to has no engine yet, so an engine's error is still about the one being left.
    openingChannel: Boolean = false,
    // The archive's own wall-clock instant while catch-up/rewind is playing; null means the picture is
    // the present, and only the real clock shows. Drives the second, framed clock at top centre.
    // Lambda for the same reason as [timeshiftOffsetSec]: this instant advances every second too.
    watchingWallMs: (() -> Long?)? = null,
    // When the programme on air ends, read as the sleep timer opens. Null = no "End of programme".
    sleepProgrammeEndMs: (() -> Long?)? = null,
    // Settings → "Left and right rewind live TV": with the controls hidden, Left/Right on a
    // catch-up channel scrub instead of opening the lists. Films always seek.
    liveLeftRightRewinds: Boolean = false,
    // Sports Hub — only for a channel started from a match; all null means the plain Live player.
    // The match's score line under the channel name, drawn only while the controls are up.
    matchLine: (@Composable () -> Unit)? = null,
    // The other channels showing the match, and their count for the tool's label.
    onOtherChannels: (() -> Unit)? = null,
    otherChannelsCount: Int = 0,
    // The match page.
    // A goal toast for another followed match is up: OK switches to it instead of showing the controls.
    onToastOk: (() -> Unit)? = null,
    // Live only: the Sources button and its list. Null hides the button.
    sources: HudSources? = null,
) {
    // Nothing that ticks is read in this root scope: with the controls hidden it used to recompose
    // the whole HUD once a second for a position nobody could see. The offset, the archive clock and the
    // position are handed down as lambdas and read by the piece that draws them.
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
    val streamChips by player.streamChips.collectAsStateWithLifecycle()
    val engineChip by player.engineChip.collectAsStateWithLifecycle()
    val audioCount by player.audioCount.collectAsStateWithLifecycle()
    val audioDelayMs by player.audioDelayMs.collectAsStateWithLifecycle()
    val tunneled by player.audioDelayTunneled.collectAsStateWithLifecycle()
    val audioDelayRemembered by player.audioDelayRemembered.collectAsStateWithLifecycle()
    val subCount by player.subCount.collectAsStateWithLifecycle()
    val zoomMode by player.zoomMode.collectAsStateWithLifecycle()
    val speed by player.speed.collectAsStateWithLifecycle()
    val isLive = player.isLiveContent
    // A live channel that does not play: a message over the hidden controls, so every channel key goes on
    // working. mpv may not call itself live yet when it was given nothing to open; compatMode knows better.
    val liveFailure = rememberLiveFailure(isLive || compatMode != null, error, errorInfo?.reason)

    val nextUp by player.nextUp.collectAsStateWithLifecycle()
    // The sleep timer's "End of episode" stops there, so there is no next to count down to.
    val stopsAtItemEnd by player.stopsAtItemEnd.collectAsStateWithLifecycle()

    var dialog by remember { mutableStateOf(HudDialog.NONE) }
    val playFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    val catchFocus = remember { FocusRequester() }
    val nextFocus = remember { FocusRequester() }
    // The timeline, and whether the next reveal of the controls lands on it rather than Play.
    val seekFocus = remember { FocusRequester() }
    var focusSeekOnShow by remember { mutableStateOf(false) }

    // Skip intro & credits: core decides what the button does and when the episode moves on.
    val skip = org.koin.compose.koinInject<tv.own.owntv.player.SkipSegmentController>()
    val activeSkip by skip.active.collectAsStateWithLifecycle()
    val upNext by skip.upNext.collectAsStateWithLifecycle()
    val autoPlayNext by skip.autoPlayNext.collectAsStateWithLifecycle()
    val skipButtonShow by skip.buttonShow.collectAsStateWithLifecycle()
    val skipFocus = remember { FocusRequester() }

    // Next-episode countdown card (VOD queues only): appears at core's card time — 30 s before the
    // end of the file, or at the start of the end credits when they are known — counts down to the
    // advance, and offers Play now / Cancel. Skipping the end credits automatically shows a short
    // notice instead, which any key turns into watching the credits. With auto-play next off there is no
    // countdown: the card waits for a press.
    var autoNextDismissed by remember { mutableStateOf(false) }
    // Derived, so the root recomposes when the card appears or goes, not on every position tick.
    val msToAdvance: () -> Long = { if (!isLive && duration > 0L) upNext.advanceAtMs - position.value else Long.MAX_VALUE }
    val nextCardDue by remember(isLive, duration, upNext, autoPlayNext) {
        derivedStateOf { !isLive && nextCardDue(position.value, duration, upNext, autoPlayNext) }
    }
    // Re-arm when the queued next episode changes (i.e. after an advance to a new item), once the playhead has
    // left the old one's end: a link that takes a moment to resolve must not bring the card back meanwhile.
    val cardDueNow by rememberUpdatedState(nextCardDue)
    LaunchedEffect(nextUp, nav.hasNext) {
        snapshotFlow { cardDueNow }.first { !it }
        autoNextDismissed = false
    }
    // An episode the playlist gives no title has the card too, with its show and code.
    val nextDue = !isLive && error == null && nav.hasNext && nextUp != null && !stopsAtItemEnd &&
        nextCardDue && !autoNextDismissed
    val showNextCard = nextDue && !upNext.notice
    val showNextNotice = nextDue && upNext.notice

    var controlsVisible by remember { mutableStateOf(true) }
    var showInfo by remember { mutableStateOf(false) } // stream technical-info overlay
    // Used only by "Report this stream", which writes the current readout into the playback log.
    val reportContext = androidx.compose.ui.platform.LocalContext.current
    val reportResources = androidx.compose.ui.platform.LocalResources.current
    var wakeTick by remember { mutableIntStateOf(0) }
    val forceShow = (error != null && liveFailure == null) || dialog != HudDialog.NONE
    // First Back hides the controls (instead of leaving the channel); with the controls already hidden
    // this handler is disabled, so Back falls through to the shell, which exits the player. Also disabled
    // while an error/dialog is up (a dialog handles its own Back; an error should exit).
    BackHandler(enabled = controlsVisible && !forceShow && liveFailure == null) { controlsVisible = false }
    // Channel zap (live only): a brief "now watching" card on up/down without revealing the full HUD.
    val canZap = onChannelUp != null && onChannelDown != null
    var channelFlash by remember { mutableIntStateOf(0) }
    var showFlash by remember { mutableStateOf(false) }
    LaunchedEffect(channelFlash) { if (channelFlash > 0) { showFlash = true; delay(3000); showFlash = false } }

    val toast = tv.own.owntv.ui.components.rememberInAppToast()
    // The skip button: for its first seconds (and whenever the controls are up), or the whole part.
    val skipWindowOpen by remember(activeSkip, skipButtonShow) {
        derivedStateOf {
            val a = activeSkip
            a != null && skipButtonShow.showsAt(position.value - a.enteredAtMs)
        }
    }
    val showSkipPill = activeSkip != null && !isLive && error == null && !showNextCard && !showNextNotice &&
        (skipWindowOpen || controlsVisible)
    // A channel juddering on ExoPlayer: say once that the other engine may play it smoothly. Longer than
    // usual: it has to be read.
    val smoothnessHint by player.smoothnessHint.collectAsStateWithLifecycle()
    val smoothnessHintText = stringResource(R.string.player_smoothness_hint)
    LaunchedEffect(smoothnessHint) {
        if (smoothnessHint) {
            toast.show(smoothnessHintText, durationMs = 6_000)
        }
    }

    // ---- Direct tune (channel-number entry) ----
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
        (if (d < 0) onChannelUp else onChannelDown)?.invoke(); channelFlash++
    }

    // Only for the "report this stream" button, whose readout is now gathered off the main thread.
    val hudScope = androidx.compose.runtime.rememberCoroutineScope()

    LaunchedEffect(forceShow, liveFailure != null) {
        if (forceShow) controlsVisible = true else if (liveFailure != null) controlsVisible = false
    }
    LaunchedEffect(controlsVisible, player) { if (controlsVisible) player.refreshStreamChips() }
    DisposableEffect(showInfo, player) {
        if (showInfo) player.refreshStreamChips()
        player.setBitrateTrackingEnabled(showInfo)
        onDispose { player.setBitrateTrackingEnabled(false) }
    }
    LaunchedEffect(controlsVisible, wakeTick, forceShow, inert) {
        // Don't auto-hide under an overlay — hiding is what triggers the catch-all focus grab below.
        if (controlsVisible && !forceShow && !inert) { delay(4500); controlsVisible = false }
    }
    // Keyed on the button only while the controls are hidden: with them up, the button appearing or going
    // must not move focus — it would pull a scrub on the timeline back to Play.
    val skipPillTakesFocus = showSkipPill && !controlsVisible
    var hudHasFocus by remember { mutableStateOf(false) }
    // A failure message must hear every key: focus that was lost while it is up comes back.
    val focusLost = (liveFailure != null || error != null) && !hudHasFocus
    LaunchedEffect(controlsVisible, error, dialog, inert, showNextCard, skipPillTakesFocus, liveFailure?.button, focusLost) {
        // Never steal focus while a dialog is open (its rows own it) or while a shell overlay is up
        // (inert — the overlay owns the D-pad); when either closes this re-runs and hands focus back.
        if (dialog != HudDialog.NONE || inert) return@LaunchedEffect
        // The next-episode countdown card owns focus while it's up so Play now / Cancel are reachable.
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
                // Falls back to Play when no timeline is drawn after all (no duration yet, say).
                toSeek -> runCatching { seekFocus.requestFocus() }.onFailure { runCatching { playFocus.requestFocus() } }
                else -> runCatching { playFocus.requestFocus() }
            }
        // With the controls hidden the skip button takes focus, so OK skips; the controls keep theirs.
        } else if (skipPillTakesFocus) {
            runCatching { skipFocus.requestFocus() }.onFailure { runCatching { catchFocus.requestFocus() } }
        } else runCatching { catchFocus.requestFocus() }
    }

    // The player sits over opaque video (never a glass surface — see Glass.kt), so its HUD buttons
    // stay flat regardless of glass mode: opt out of the DIALOGS default explicitly.
    val failureButton = liveFailure != null && liveFailure.button != FailureButton.NONE
    Box(
        modifier = modifier.fillMaxSize()
            .onFocusChanged { hudHasFocus = it.hasFocus }
            .playerHudKeys(
                directTune = directTune,
                remoteOptions = remoteOptions,
                layoutDirection = layoutDirection,
                controlsVisible = controlsVisible,
                inert = inert,
                dialog = dialog,
                showNextNotice = showNextNotice,
                showNextCard = showNextCard,
                showSkipPill = showSkipPill,
                liveFailure = liveFailure,
                hasError = error != null,
                isLive = isLive,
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
                onScrubLive = onScrubLive,
                onSeekVod = { back ->
                    val step = player.seekStepMs.value
                    player.seekBy(if (back) -step else step)
                },
                onFocusSeekOnShow = { focusSeekOnShow = true },
                onToastOk = onToastOk,
                onWake = { wakeTick++ },
            ),
    ) {
        if (!controlsVisible && !showNextCard) {
            Box(
                Modifier.fillMaxSize().focusRequester(catchFocus).focusable(enabled = !failureButton)
                    .onKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key != Key.Back) { controlsVisible = liveFailure == null; true } else false },
            )
        }

        // Stream technical info — drawn over everything (and kept up even when the controls auto-hide), so
        // you can read live bitrate/buffer while watching. Toggled from the bottom bar's info button.
        if (showInfo) {
            // Sits clear of the taller unified top strip (logo + guide) rather than under a title row.
            StreamInfoOverlay(player, modifier = Modifier.align(Alignment.TopEnd).padding(top = 112.dp, end = 20.dp))
        }

        // Top-left OSD stack: the channel card (briefly on a zap, or the freshly tuned channel) plus the
        // direct-tune card, which pushes down under it. Drawn outside the controls-visible block so both
        // zapping and digit entry stay visible with the HUD hidden. With the controls up the unified top
        // strip already names the channel, so only a direct tune — whose card names the channel the stream
        // is still switching to — draws here.
        val tuned = (directTune.tuneOsd as? TuneOsd.Tuned)?.info
        // It names the channel itself, so the channel's card is away while it is up.
        if (liveFailure != null) {
            // The tuned channel, while the shell still names the one before.
            val named = tuned?.takeIf { it.name != zapChannel?.name } ?: zapChannel
            LiveFailureMessage(
                liveFailure, rememberFailedChannel(player, named), LiveFailurePolicy.zapKeys(remoteOptions, canZap), retryFocus,
                onRetry = onRetry, onClose = onBack,
            )
        } else if (error != null) {
            VodFailureMessage(player, error, errorInfo?.reason, retryFocus, onRetry = onRetry, onClose = onBack)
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
            when (val osd = directTune.tuneOsd) {
                is TuneOsd.Entry -> ChannelNumberCard(osd.digits)
                is TuneOsd.Message -> ChannelNumberCard(osd.digits, error = osd.text)
                is TuneOsd.Tuned, null -> Unit
            }
        }

        // The REC badge, and it is deliberately OUTSIDE `if (controlsVisible)`.
        //
        // A toast only says that a recording started, so without this one
        // running behind the picture would be completely invisible — which is the one thing that
        // must not happen. It is drawn whenever anything is recording, HUD up or down, and it is not
        // focusable and not interactive: stopping a recording is the Recordings screen's job, and a
        // stop button one stray D-pad press from the middle of a programme is not a kindness.
        RecordingBadge(modifier = Modifier.align(Alignment.TopEnd))

        // A failure message has the whole screen: no title strip, no clock and no transport behind it.
        if (controlsVisible && error == null) {
            // Scrims: a FLAT semi-transparent panel behind the controls, feathered to transparent only at
            // the inner edge. A pure gradient faded out exactly where the chips and the Now/Next text sit,
            // so those washed out on bright scenes; a hard-edged band would instead draw a visible seam
            // across the picture. The colour stops give the panel first, then the feather.
            Box(Modifier.align(Alignment.TopStart).fillMaxWidth().height(210.dp)
                .gradientWash(
                    vertical = true,
                    0.0f to hudShade(0.72f),
                    0.5f to hudShade(0.68f),
                    1.0f to Color.Transparent,
                ))
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(260.dp)
                .gradientWash(
                    vertical = true,
                    0.0f to Color.Transparent,
                    0.45f to hudShade(0.68f),
                    1.0f to hudShade(0.78f),
                ))

            // The active engine (MPV/EXO) leads the mini chips so users can always tell which player is on.
            // One unified strip: back · logo · chips-over-channel-name · Now/Next guide. The channel name
            // used to be drawn twice (here and in a floating card below), with the guide stranded on the
            // right edge — that space belongs to the history list now.
            TopBar(
                player, isLive,
                // The details of the picture being left say nothing about the channel gone to.
                listOfNotNull(engineChip) + if (openingChannel) emptyList() else streamChips.ifEmpty { listOfNotNull(videoRes) },
                duration, onBack,
                modifier = Modifier.align(Alignment.TopStart),
                opening = (tuned ?: zapChannel).takeIf { openingChannel },
                below = matchLine,
                trailing = liveEpgCard,
                centre = { PlayerClock(watchingMs = watchingWallMs?.invoke()) },
            )

            CenterControls(player, nav, isPlaying, isLive, onRewindLive, onForwardLive, timeshiftOffset, playFocus, modifier = Modifier.align(Alignment.Center))

            val reportDuration = duration.takeIf { it > 0 }?.let { formatTime(it) }
            val reportSavedMessage = stringResource(R.string.player_report_saved)

            BottomBar(
                seekFocus = seekFocus,
                seekUpFocus = if (showSkipPill) skipFocus else null,
                player = player, isLive = isLive, position = { position.value }, duration = duration,
                volume = volume, audioCount = audioCount, subCount = subCount, zoomMode = zoomMode,
                speedLabel = formatSpeed(speed),
                onScrubLive = onScrubLive, timeshiftOffset = timeshiftOffset, onGoToLive = onGoToLive,
                liveProgrammes = liveProgrammes,
                liveGaps = liveGaps,
                onOpenJumpBack = if (onJumpBack != null || onOpenArchive != null) { { hudScope.launch { if (onOpenArchive?.invoke() != true) dialog = HudDialog.JUMP_BACK } } } else null,
                jumpBackIsArchive = catchupOpensArchive,
                onPreviousChannel = onPreviousChannel,
                onOtherChannels = onOtherChannels, otherChannelsCount = otherChannelsCount,
                hasSources = sources != null,
                compatMode = compatMode, onToggleCompatMode = onToggleCompatMode,
                vodOnExo = vodOnExo, onToggleVodEngine = onToggleVodEngine,
                onInfo = { showInfo = !showInfo }, infoOn = showInfo,
                onReport = {
                    val meta = player.currentMeta.value
                    // The readout is gathered on the player's own thread now, so the report is
                    // written from a coroutine. The confirmation still flashes immediately — the user
                    // pressed a button and must see it acknowledged.
                    // Read at the press, not per tick.
                    val reportPosition = tv.own.owntv.ui.components.formatTimestamp(reportResources, position.value)
                    hudScope.launch {
                        val snapshot = buildString {
                            appendLine(player.streamInfo().joinToString("\n") { (k, v) -> "  $k: $v" })
                            appendLine("  position: $reportPosition${reportDuration?.let { " / $it" }.orEmpty()}")
                        }
                        PlaybackErrorLog.report(
                            context = reportContext,
                            engine = engineChip ?: "?",
                            live = isLive,
                            title = meta.title,
                            snapshot = snapshot,
                        )
                    }
                    toast.show(reportSavedMessage, kind = tv.own.owntv.ui.components.ToastKind.SUCCESS)
                },
                favorite = favorite, onToggleFavorite = onToggleFavorite,
                onOpenDialog = { dialog = it }, onPip = onPip, onAudioMode = onAudioMode,
                onMultiview = onMultiview, onRecordThis = onRecordThis, recordingThis = recordingThis, onBack = onBack,
                modifier = Modifier.align(Alignment.BottomStart),
            )
        }

        // Next-episode countdown card (VOD queue only) — surfaces the automatic advance with Next up /
        // Cancel. Shown independently of the main controls so it appears even after they auto-hide.
        val nextContent = remember(nextUp) { nextEpisodeContent(nextUp) }
        val nextCardBottom = if (controlsVisible) SKIP_PILL_BOTTOM else MonoThemeTokens.spacing.tvSafeVertical
        if (showNextCard) {
            // Back means "stay here", like the second button; the next Back leaves the player.
            BackHandler(enabled = dialog == HudDialog.NONE && !inert) { autoNextDismissed = true; player.cancelAutoNext() }
            MonoNextEpisodeCard(
                next = nextContent,
                seconds = if (autoPlayNext) ({ ((msToAdvance() + 999L) / 1000L).toInt().coerceIn(0, 30) }) else null,
                playFocus = nextFocus,
                onPlayNow = { autoNextDismissed = true; player.next() },
                onStay = { autoNextDismissed = true; player.cancelAutoNext() },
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
                    onSkip = { skip.skip() },
                    // With the controls hidden the button holds focus; any key but OK and Back still
                    // brings the controls up, as it would without the button.
                    // Clear of the controls' dock, which reaches higher than the next-episode card's spot.
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 28.dp, bottom = SKIP_PILL_BOTTOM)
                        .onKeyEvent { e ->
                            if (!controlsVisible && e.type == KeyEventType.KeyDown && e.key != Key.Back && !isPlayerOkKey(e.key)) {
                                controlsVisible = true
                                true
                            } else false
                        },
                )
            }
        }

        // Status overlay (always shown).
        when {
            error != null -> Unit // its message is drawn above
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
                onSelect = { player.selectAudio(it.mpvId); dialog = HudDialog.NONE }, onOff = null,
                onDismiss = { dialog = HudDialog.NONE },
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
                onSelect = { player.selectSubtitle(it.mpvId); dialog = HudDialog.NONE },
                onOff = { player.disableSubtitles(); dialog = HudDialog.NONE },
                onDismiss = { dialog = HudDialog.NONE },
                onSearchSubtitles = onSearchSubtitles?.let { open -> { dialog = HudDialog.NONE; open() } },
                onSelectLocalSubtitle = onSelectLocalSubtitle?.let { open -> { dialog = HudDialog.NONE; open() } },
                onFindSubtitleInFolder = onFindSubtitleInFolder?.let { open -> { dialog = HudDialog.NONE; open() } },
                // Subtitle timing: only when adjustment applies to the ACTIVE subtitle on the
                // current engine (any mpv text sub; external side-loads on ExoPlayer).
                subDelayMs = subDelay,
                onAdjustSubDelay = if (player.subtitleTimingAvailable()) player::adjustSubtitleDelay else null,
                onResetSubDelay = player::resetSubtitleDelay,
            )
        }
        HudDialog.SPEED -> SpeedDialog(current = speed, onSelect = { player.setSpeed(it); dialog = HudDialog.NONE }, onDismiss = { dialog = HudDialog.NONE })
        HudDialog.ZOOM -> ZoomDialog(current = zoomMode, onSelect = { player.setZoomModeByUser(it); dialog = HudDialog.NONE }, onDismiss = { dialog = HudDialog.NONE })
        HudDialog.QUALITY -> {
            // Snapshot as it opens, like the track lists above: a live list would rebuild the rows.
            val heights = remember { player.videoQualities.value }
            val pick by player.videoQualityPick.collectAsStateWithLifecycle()
            QualityDialog(heights, pick, onSelect = { player.selectVideoQuality(it); dialog = HudDialog.NONE }, onDismiss = { dialog = HudDialog.NONE })
        }
        HudDialog.VOLUME -> VolumeDialog(player, onDismiss = { dialog = HudDialog.NONE })
        HudDialog.SOURCES -> sources?.let { s ->
            SourcesDialog(s, onDismiss = { dialog = HudDialog.NONE })
        } ?: run { dialog = HudDialog.NONE }
        HudDialog.SLEEP_TIMER -> SleepTimerDialog(
            timer = org.koin.compose.koinInject(),
            programmeEndMs = remember { sleepProgrammeEndMs?.invoke() },
            onDismiss = { dialog = HudDialog.NONE },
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
                options.isEmpty() && start == null -> dialog = HudDialog.NONE
                else -> tv.own.owntv.features.live.CatchupJumpDialog(
                    title = stringResource(R.string.content_catchup_jump),
                    offsetsSec = options,
                    windowSec = windowSec,
                    programmeStart = start,
                    onPick = { dialog = HudDialog.NONE; onJumpBack?.invoke(it) },
                    onDismiss = { dialog = HudDialog.NONE },
                )
            }
        }
        HudDialog.NONE -> Unit
    }
}
