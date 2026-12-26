package tv.own.owntv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import tv.own.owntv.R
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.format.localizedDecimal
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.VideoChrome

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
    val speed: Double,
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
    val onOpenEpisodes: (() -> Unit)?,
    val onOpenChannelList: (() -> Unit)?,
    val onOpenGuideOrArchive: (() -> Unit)?,
    val onGoToLive: (() -> Unit)?,
    val onScrubLive: ((Int) -> Unit)?,
    val onRecordThis: (() -> Unit)?,
    val onMultiview: (() -> Unit)?,
    val onOpenDialog: (HudDialog) -> Unit,
)

/**
 * Draws the frameless Mono HUD for either [PlayerHudLayout.DIRECTION_A] or [PlayerHudLayout.DIRECTION_B].
 * Center of the video stays 100% unobstructed in both layouts.
 */
@Composable
internal fun BoxScope.HudControlsLayer(model: HudControlsModel) {
    val layout = PlayerHudSessionLayout.current
    val meta by model.player.currentMeta.collectAsStateWithLifecycle()
    val liveEpg = model.liveNowNextFlow?.collectAsStateWithLifecycle()?.value
    val archiveEpg = model.archiveNowNextFlow?.collectAsStateWithLifecycle()?.value
    val watchingMs = model.watchingWallMs?.invoke()
    val activeEpg = if (watchingMs != null) archiveEpg ?: liveEpg else liveEpg
    val spacing = MonoThemeTokens.spacing
    val scrim = VideoChrome.Scrim

    var scrubFocused by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    if (layout == PlayerHudLayout.DIRECTION_A) {
        HudTopScrim(scrim, compact = model.isLive)
        if (model.isLive) {
            Box(
                Modifier.align(Alignment.TopEnd)
                    .padding(horizontal = spacing.tvSafeHorizontal, vertical = spacing.tvSafeVertical),
            ) { HudBorderlessClock(watchingMs = watchingMs) }
        } else {
            DirectionAVodTopHeader(meta = meta, specs = model.specs, watchingMs = watchingMs, modifier = Modifier.align(Alignment.TopStart))
        }
    }

    HudBottomScrim(scrim)
    Column(
        modifier = Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .padding(
                start = spacing.tvSafeHorizontal,
                end = spacing.tvSafeHorizontal,
                bottom = spacing.tvSafeVertical,
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HudBottomHeaderBlock(
            layout = layout,
            model = model,
            meta = meta,
            epg = activeEpg,
            fadeForScrub = scrubFocused && scrubFraction < 0.25f,
        )
        HudTimelineBlock(model, meta, activeEpg) { focused, frac ->
            scrubFocused = focused
            scrubFraction = frac
        }
        HudActionRowBlock(layout, model, meta)
    }
}

@Composable
private fun BoxScope.HudTopScrim(scrim: Color, compact: Boolean) {
    val height = if (compact) 110.dp else 190.dp
    Box(
        Modifier
            .align(Alignment.TopStart)
            .fillMaxWidth()
            .height(height)
            .background(Brush.verticalGradient(listOf(scrim.copy(alpha = 0.78f), Color.Transparent))),
    )
}

@Composable
private fun BoxScope.HudBottomScrim(scrim: Color) {
    Box(
        Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .height(270.dp)
            .background(
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    0.35f to scrim.copy(alpha = 0.55f),
                    1.0f to scrim.copy(alpha = 0.88f),
                ),
            ),
    )
}

@Composable
private fun HudBottomHeaderBlock(
    layout: PlayerHudLayout,
    model: HudControlsModel,
    meta: MediaMeta,
    epg: EpgNowNext?,
    fadeForScrub: Boolean,
) {
    val channelName = cleanHudTitle(model.opening?.name ?: meta.title)
    val logoUrl = model.opening?.logoUrl ?: meta.logoUrl
    val offsetSec = model.timeshiftOffset()
    when {
        model.isLive && layout == PlayerHudLayout.DIRECTION_A -> DirectionALiveBottomHeader(
            channelName = channelName,
            logoUrl = logoUrl,
            specs = model.specs,
            epg = epg,
            timeshiftOffsetSec = offsetSec,
            matchLine = model.matchLine,
        )
        model.isLive && layout == PlayerHudLayout.DIRECTION_B -> DirectionBLiveBottomHeader(
            channelName = channelName,
            logoUrl = logoUrl,
            specs = model.specs,
            epg = epg,
            timeshiftOffsetSec = offsetSec,
            matchLine = model.matchLine,
        )
        !model.isLive && layout == PlayerHudLayout.DIRECTION_B -> DirectionBVodBottomHeader(
            meta = meta,
            specs = model.specs,
            fadeForScrub = fadeForScrub,
        )
    }
}

@Composable
private fun HudTimelineBlock(
    model: HudControlsModel,
    meta: MediaMeta,
    epg: EpgNowNext?,
    onScrubChange: (Boolean, Float) -> Unit,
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
            previewArtworkUrl = meta.pictureUrls.firstOrNull() ?: meta.logoUrl,
            seekFocus = model.seekFocus,
            upFocus = if (model.showSkipPill) model.skipFocus else null,
            onScrubStateChange = onScrubChange,
        )
    }
}

@Composable
private fun HudActionRowBlock(layout: PlayerHudLayout, model: HudControlsModel, meta: MediaMeta) {
    if (model.isLive) {
        val behind = (model.timeshiftOffset() ?: 0) > 1
        LiveActionRow(
            isPlaying = model.isPlaying,
            playFocus = model.playFocus,
            behindLive = behind,
            onTogglePlay = { model.player.togglePlayPause() },
            onGoToLive = model.onGoToLive,
            onChannels = model.onOpenChannelList,
            onGuideOrArchive = model.onOpenGuideOrArchive,
            archiveLabel = model.catchupOpensArchive,
            onAudioSubtitles = { model.onOpenDialog(HudDialog.AUDIO) },
            onRecordThis = model.onRecordThis,
            recordingThis = model.recordingThis,
            onMultiview = model.onMultiview,
            onMore = { model.onOpenDialog(HudDialog.MORE) },
        )
    } else {
        val isSeries = meta.seasonNumber != null || meta.episodeNumber != null || model.onOpenEpisodes != null
        val speedLabel = formatSpeed(model.speed)
        VodActionRow(
            isPlaying = model.isPlaying,
            playFocus = model.playFocus,
            isSeries = isSeries,
            hasNextEpisode = model.nav.hasNext,
            speedLabel = speedLabel,
            speedActive = speedLabel != stringResource(R.string.player_speed_normal_short),
            showBottomClock = layout == PlayerHudLayout.DIRECTION_B,
            onTogglePlay = { model.player.togglePlayPause() },
            onEpisodesOrRestart = {
                if (isSeries && model.onOpenEpisodes != null) {
                    model.onOpenEpisodes.invoke()
                } else {
                    model.player.seekTo(0L)
                }
            },
            onAudioSubtitles = { model.onOpenDialog(HudDialog.AUDIO) },
            onSpeed = { model.onOpenDialog(HudDialog.SPEED) },
            onNextEpisode = { model.player.next() },
            onMore = { model.onOpenDialog(HudDialog.MORE) },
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
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = MonoThemeTokens.shapes.medium
    val ink = if (focused) colors.onFocus else VideoChrome.Ink
    Row(
        modifier = modifier
            .focusRequester(focus)
            .clip(shape)
            .background(if (focused) colors.focusFill else colors.popupSurfaceBare.copy(alpha = 0.85f))
            .border(1.dp, if (focused) colors.focusFill else colors.popupBorder, shape)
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
