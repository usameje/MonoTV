package tv.own.owntv.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import tv.own.owntv.R
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.format.localizedDecimal
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

internal const val LIVE_SCRUB_STEP_SEC = 60

@Composable
internal fun formatTime(ms: Long): String = tv.own.owntv.ui.components.formatTimestamp(ms)

@Composable
internal fun mmss(sec: Int): String = tv.own.owntv.ui.components.formatTimestamp(sec * 1000L)

internal fun volumeIcon(volume: Int): OwnTVIcon = when {
    volume == 0 -> OwnTVIcon.VOLUME_MUTE
    volume < 50 -> OwnTVIcon.VOLUME_LOW
    else -> OwnTVIcon.VOLUME_HIGH
}

@Composable
internal fun formatSpeed(speed: Double): String = if (speed == 1.0) {
    stringResource(R.string.player_speed_normal_short)
} else {
    stringResource(R.string.player_speed, localizedDecimal(speed))
}

/** State bundle passed from [PlayerHud] to [HudControlsLayer] to keep composables concise. */
internal data class HudControlsModel(
    val player: PlaybackEngine,
    val isLive: Boolean,
    val isPlaying: Boolean,
    val position: () -> Long,
    val duration: Long,
    val nav: NavState,
    val specs: List<String>,
    val opening: DirectTuneChannelInfo?,
    val timeshiftOffset: () -> Int?,
    val watchingWallMs: (() -> Long?)?,
    val liveProgrammes: List<LiveProgramme>,
    val liveGaps: () -> List<LongRange>,
    val liveNowNextFlow: StateFlow<EpgNowNext?>?,
    val archiveNowNextFlow: StateFlow<EpgNowNext?>?,
    val matchLine: (@Composable () -> Unit)?,
    val playFocus: FocusRequester,
    val seekFocus: FocusRequester,
    val skipFocus: FocusRequester,
    val showSkipPill: Boolean,
    val recordingThis: Boolean,
    val catchupOpensArchive: Boolean,
    val episodes: List<HudEpisodeItem>,
    val liveChannels: List<HudLiveChannelItem>,
    val onOpenGuideOrArchive: (() -> Unit)?,
    val onGoToLive: (() -> Unit)?,
    val onScrubLive: ((Int) -> Unit)?,
    val onRecordThis: (() -> Unit)?,
    val onOpenDialog: (HudDialog) -> Unit,
    val onOpenShelf: (() -> Unit)?,
    val scrubbingVod: Boolean = false,
    val scrubPositionMs: Long? = null,
)

/**
 * Draws the unified Cinema HUD for both VOD and Live TV.
 * Center of the video stays 100% unobstructed; bottom shows a slim white timeline, circular action
 * buttons, and a subtle low-profile shelf affordance cue (`⌄ Episodes` / `⌄ On now`) when available.
 */
@Composable
internal fun BoxScope.HudControlsLayer(model: HudControlsModel) {
    val meta by model.player.currentMeta.collectAsStateWithLifecycle()
    val liveEpg = model.liveNowNextFlow?.collectAsStateWithLifecycle()?.value
    val archiveEpg = model.archiveNowNextFlow?.collectAsStateWithLifecycle()?.value
    val watchingMs = model.watchingWallMs?.invoke()
    val activeEpg = if (watchingMs != null) archiveEpg ?: liveEpg else liveEpg
    val spacing = MonoThemeTokens.spacing
    val hasShelf = if (model.isLive) model.onOpenShelf != null else model.episodes.isNotEmpty()
    val channelName = cleanLiveChannelTitle(model.opening?.name ?: meta.title)
    val logoUrl = model.opening?.logoUrl ?: meta.logoUrl

    if (!model.isLive) {
        AnimatedVisibility(
            visible = !model.scrubbingVod,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.TopStart),
        ) {
            Box(Modifier.fillMaxWidth()) {
                HudTopScrim()
                PrimeVodTopHeader(
                    meta = meta,
                    specs = model.specs,
                    watchingMs = watchingMs,
                    modifier = Modifier.align(Alignment.TopStart),
                )
            }
        }
    }

    val actionRowAlpha by animateFloatAsState(
        targetValue = if (model.scrubbingVod) 0f else 1f,
        animationSpec = tween(150),
    )

    HudBottomScrim(
        subtle = model.scrubbingVod,
        height = if (model.isLive) 316.dp else 230.dp,
        isLiveFull = model.isLive,
    )
    Column(
        modifier = Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .padding(
                start = spacing.tvSafeHorizontal,
                end = spacing.tvSafeHorizontal,
                bottom = if (hasShelf) 22.dp else spacing.tvSafeVertical,
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (model.isLive) {
            LiveBottomMetadataBlock(
                channelName = channelName,
                logoUrl = logoUrl,
                epg = activeEpg,
                specs = model.specs,
                timeshiftOffsetSec = model.timeshiftOffset(),
                watchingMs = watchingMs,
                matchLine = model.matchLine,
            )
        }
        PlayerLtr { HudTimelineBlock(model, activeEpg) }
        // Keep the action row + shelf cue layout space reserved during active VOD scrubbing so
        // the timeline stays at the exact same vertical height (clear of burned-in subtitles).
        Column(
            modifier = Modifier
                .graphicsLayer { alpha = actionRowAlpha }
                .focusProperties { canFocus = !model.scrubbingVod }
                .then(if (model.scrubbingVod) Modifier.clearAndSetSemantics {} else Modifier),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PlayerLtr { HudActionRowBlock(model) }
            if (hasShelf && model.onOpenShelf != null) {
                HudShelfAffordanceCue(
                    isLive = model.isLive,
                    onClick = model.onOpenShelf,
                )
            }
        }
    }
}

/** The controls are drawn while they are up and nothing stands over the player ([inert]: the channel list, a search). */
internal fun hudControlsShown(controlsVisible: Boolean, hasError: Boolean, inert: Boolean): Boolean =
    controlsVisible && !hasError && !inert

/** True when Live TV channel zapping should show ONLY the bottom Live metadata + timeline peek. */
internal fun shouldShowLiveZapPeek(
    isLive: Boolean,
    showFlash: Boolean,
    hasTuned: Boolean,
    controlsVisible: Boolean,
    menuOrShelfOpen: Boolean,
    hasError: Boolean,
    hasLiveFailure: Boolean,
): Boolean = isLive && !controlsVisible && !menuOrShelfOpen && !hasError && !hasLiveFailure && (showFlash || hasTuned)

/**
 * Bottom-only Live TV zap peek shown during channel zapping: compact bottom gradient +
 * [LiveBottomMetadataBlock] + thin non-focused progress bar directly underneath, with zero top
 * header, zero top scrim, zero action buttons, and zero shelf cue.
 */
@Composable
internal fun BoxScope.HudLiveZapBottomPeekLayer(
    player: PlaybackEngine,
    zapInfo: DirectTuneChannelInfo?,
    specs: List<String>,
    timeshiftOffsetSec: Int?,
    watchingWallMs: (() -> Long?)?,
    liveNowNextFlow: StateFlow<EpgNowNext?>?,
    archiveNowNextFlow: StateFlow<EpgNowNext?>?,
    matchLine: (@Composable () -> Unit)?,
) {
    val meta by player.currentMeta.collectAsStateWithLifecycle()
    val liveEpg = liveNowNextFlow?.collectAsStateWithLifecycle()?.value
    val archiveEpg = archiveNowNextFlow?.collectAsStateWithLifecycle()?.value
    val watchingMs = watchingWallMs?.invoke()
    val activeEpg = if (watchingMs != null) archiveEpg ?: liveEpg else liveEpg
    val channelName = cleanLiveChannelTitle(zapInfo?.shown?.name ?: zapInfo?.name ?: meta.title)
    val logoUrl = zapInfo?.logoUrl ?: meta.logoUrl
    val spacing = MonoThemeTokens.spacing

    HudBottomScrim(height = 220.dp)
    Column(
        modifier = Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .padding(horizontal = spacing.tvSafeHorizontal, vertical = spacing.tvSafeVertical),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LiveBottomMetadataBlock(
            channelName = channelName,
            logoUrl = logoUrl,
            epg = activeEpg,
            specs = specs,
            timeshiftOffsetSec = timeshiftOffsetSec,
            watchingMs = watchingMs,
            matchLine = matchLine,
        )
        LiveZapProgressBar(
            epg = activeEpg,
            offsetSec = timeshiftOffsetSec,
        )
    }
}

/**
 * Strict mutual-exclusion header rendered ONLY for VOD when a menu, bottom bar, side panel, or
 * shelf is open (Live TV keeps a 100% empty top frame).
 */
@Composable
internal fun BoxScope.HudMinimalHeaderLayer(
    player: PlaybackEngine,
    isLive: Boolean,
    opening: DirectTuneChannelInfo?,
    liveNowNextFlow: StateFlow<EpgNowNext?>?,
    archiveNowNextFlow: StateFlow<EpgNowNext?>?,
    watchingWallMs: (() -> Long?)?,
) {
    if (isLive) return
    val meta by player.currentMeta.collectAsStateWithLifecycle()

    HudTopScrim(compact = true)
    MinimalQuietHeader(
        isLive = false,
        meta = meta,
        channelName = meta.title.orEmpty(),
        logoUrl = null,
        epg = null,
        modifier = Modifier.align(Alignment.TopStart),
    )
}

@Composable
private fun BoxScope.HudTopScrim(compact: Boolean = false) {
    val palette = PlayerHudTheme.palette
    Box(
        Modifier
            .align(Alignment.TopStart)
            .fillMaxWidth()
            .height(if (compact) 136.dp else 216.dp)
            .background(topHudScrimBrush(palette)),
    )
}

@Composable
private fun BoxScope.HudBottomScrim(
    subtle: Boolean = false,
    height: Dp = 230.dp,
    isLiveFull: Boolean = false,
) {
    val palette = PlayerHudTheme.palette
    val scrimAlpha by animateFloatAsState(
        targetValue = if (subtle) 0.78f else 1f,
        animationSpec = tween(150),
    )
    val brush = if (isLiveFull) liveBottomHudScrimBrush(palette) else bottomHudScrimBrush(palette)
    Box(
        Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .height(height)
            .graphicsLayer { alpha = scrimAlpha }
            .background(brush),
    )
}

@Composable
private fun HudTimelineBlock(
    model: HudControlsModel,
    epg: EpgNowNext?,
) {
    when {
        model.isLive || model.onScrubLive != null -> LiveMonoTimeline(
            epg = epg,
            offsetSec = model.timeshiftOffset(),
            programmes = model.liveProgrammes,
            gaps = model.liveGaps,
            onScrubLive = model.onScrubLive,
            seekFocus = model.seekFocus,
        )
        model.duration > 0L -> VodMonoTimeline(
            player = model.player,
            position = model.position,
            duration = model.duration,
            seekFocus = model.seekFocus,
            upFocus = if (model.showSkipPill) model.skipFocus else null,
            scrubbing = model.scrubbingVod,
            scrubPositionMs = model.scrubPositionMs,
        )
    }
}

@Composable
private fun HudActionRowBlock(model: HudControlsModel) {
    if (model.isLive) {
        val offset = model.timeshiftOffset()
        val behind = (offset ?: 0) > 1
        LiveActionRow(
            isPlaying = model.isPlaying,
            showPlayPause = model.onScrubLive != null || offset != null,
            playFocus = model.playFocus,
            behindLive = behind,
            onTogglePlay = { model.player.togglePlayPause() },
            onGoToLive = model.onGoToLive,
            onSubtitles = { model.onOpenDialog(HudDialog.SUBS) },
            onAudio = { model.onOpenDialog(HudDialog.AUDIO) },
            onGuideOrArchive = model.onOpenGuideOrArchive,
            archiveLabel = model.catchupOpensArchive,
            onRecordThis = model.onRecordThis,
            recordingThis = model.recordingThis,
            onMore = { model.onOpenDialog(HudDialog.MORE) },
            onOpenShelf = model.onOpenShelf,
        )
    } else {
        VodActionRow(
            isPlaying = model.isPlaying,
            playFocus = model.playFocus,
            hasNextEpisode = model.nav.hasNext,
            onTogglePlay = { model.player.togglePlayPause() },
            onNextOrRestart = {
                if (model.nav.hasNext) model.player.next() else model.player.seekTo(0L)
            },
            onSubtitles = { model.onOpenDialog(HudDialog.SUBS) },
            onAudio = { model.onOpenDialog(HudDialog.AUDIO) },
            onMore = { model.onOpenDialog(HudDialog.MORE) },
            onOpenShelf = model.onOpenShelf,
        )
    }
}

/** Frameless Skip Intro / Skip Credits pill positioned cleanly above the right end of the timeline. */
@Composable
internal fun SkipPill(
    action: tv.own.owntv.player.SkipAction,
    focus: FocusRequester,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = PlayerHudTheme.palette
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = MonoThemeTokens.shapes.medium
    val ink = if (focused) palette.onFocus else palette.ink
    Row(
        modifier = modifier
            .focusRequester(focus)
            .clip(shape)
            .background(if (focused) palette.focusFill else palette.hudControlSurface)
            .clickable(interactionSource = interaction, indication = null, onClick = onSkip)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OwnTVIcon(OwnTVIcon.SKIP_NEXT, tint = ink, filled = true, modifier = Modifier.size(16.dp))
        MonoText(
            text = stringResource(
                when (action) {
                    tv.own.owntv.player.SkipAction.SKIP_INTRO -> R.string.player_skip_intro
                    tv.own.owntv.player.SkipAction.SKIP_RECAP -> R.string.player_skip_recap
                    tv.own.owntv.player.SkipAction.SKIP_CREDITS -> R.string.player_skip_credits
                    tv.own.owntv.player.SkipAction.SKIP_PREVIEW -> R.string.player_skip_preview
                    tv.own.owntv.player.SkipAction.NEXT_EPISODE -> R.string.content_action_next_episode
                },
            ),
            style = MonoThemeTokens.typography.button.copy(fontWeight = FontWeight.SemiBold),
            color = ink,
            maxLines = 1,
        )
    }
}
