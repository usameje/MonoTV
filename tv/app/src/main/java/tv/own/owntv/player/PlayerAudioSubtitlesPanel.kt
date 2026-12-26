package tv.own.owntv.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.displayLabel
import tv.own.owntv.ui.components.longPressMenuGuard
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.components.MonoSidePanelDivider
import tv.own.owntv.ui.shared.components.MonoSidePanelRow
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val TWO_COL_PANEL_WIDTH = 620.dp
private const val TRACK_POLL_INTERVAL_MS = 300L
private const val TRACK_POLL_LIMIT = 20

/**
 * Netflix-style 2-column Audio & Subtitles end-anchored MonoSidePanel (`0.97f` near-opaque surface
 * + hairline border): AUDIO on start, SUBTITLES on end, plus a quick footer row for Subtitle Style,
 * Timing & Sync, and Add / Search Subtitles.
 */
@Composable
internal fun AudioSubtitlesPanel(
    player: PlaybackEngine,
    focusSubtitles: Boolean,
    onOpenSubtitleStyle: () -> Unit,
    onOpenTimingSync: () -> Unit,
    onOpenAddSubtitles: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var audioTracks by remember { mutableStateOf(player.audioTracks()) }
    var subTracks by remember { mutableStateOf(player.textTracks()) }
    val subDelayMs by player.subDelayMs.collectAsStateWithLifecycle()
    val chips by player.streamChips.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        repeat(TRACK_POLL_LIMIT) {
            if (audioTracks.isNotEmpty() && subTracks.isNotEmpty()) return@LaunchedEffect
            delay(TRACK_POLL_INTERVAL_MS)
            if (audioTracks.isEmpty()) audioTracks = player.audioTracks()
            if (subTracks.isEmpty()) subTracks = player.textTracks()
        }
    }
    val initialFocus = remember { FocusRequester() }
    LaunchedEffect(audioTracks.size, subTracks.size) {
        repeat(8) {
            withFrameNanos { }
            if (runCatching { initialFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            delay(40)
        }
    }
    BackHandler { onDismiss() }
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shape = MonoThemeTokens.shapes.large

    OwnTVPopup(onDismissRequest = onDismiss, stageLayout = true, stageScaled = false) {
        Box(
            Modifier.fillMaxSize().background(colors.scrim).longPressMenuGuard(),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = spacing.tvSafeHorizontal, vertical = spacing.tvSafeVertical)
                    .width(TWO_COL_PANEL_WIDTH)
                    .fillMaxHeight()
                    .background(colors.popupSurfaceBare, shape)
                    .border(1.dp, colors.popupBorder, shape)
                    .padding(20.dp)
                    .trapAllFocusExit()
                    .focusGroup(),
            ) {
                AudioSubtitlesHeader(chips)
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    AudioTrackColumn(
                        tracks = audioTracks,
                        focusFirst = !focusSubtitles,
                        initialFocus = initialFocus,
                        onSelect = {
                            player.selectAudio(it.id)
                            audioTracks = player.audioTracks()
                        },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    Box(Modifier.fillMaxHeight().width(1.dp).background(colors.popupBorder))
                    SubtitleTrackColumn(
                        tracks = subTracks,
                        focusFirst = focusSubtitles,
                        initialFocus = initialFocus,
                        onOff = {
                            player.disableSubtitles()
                            subTracks = player.textTracks()
                        },
                        onSelect = {
                            player.selectSubtitle(it.id)
                            subTracks = player.textTracks()
                        },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
                MonoSidePanelDivider()
                AudioSubtitlesFooter(
                    subDelayMs = subDelayMs,
                    showTiming = player.subtitleTimingAvailable() || player.audioDelayAvailable(),
                    onOpenSubtitleStyle = onOpenSubtitleStyle,
                    onOpenTimingSync = onOpenTimingSync,
                    onOpenAddSubtitles = onOpenAddSubtitles,
                )
            }
        }
    }
}

@Composable
private fun AudioSubtitlesHeader(chips: List<String>) {
    val colors = MonoThemeTokens.colors
    val sep = stringResource(R.string.player_metadata_separator)
    val summary = formatTechSpecs(chips, null).takeLast(2).joinToString(sep).westernDigits()
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = MonoSidePanelDefaults.TextInset),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoText(
            text = stringResource(R.string.player_audio_and_subtitles),
            style = MonoThemeTokens.typography.title,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (summary.isNotBlank()) {
            MonoText(
                text = summary,
                style = MonoThemeTokens.typography.meta,
                color = colors.onSurfaceMuted,
                maxLines = 1,
                textDirection = TextDirection.Ltr,
            )
        }
    }
}

@Composable
private fun AudioTrackColumn(
    tracks: List<TrackOption>,
    focusFirst: Boolean,
    initialFocus: FocusRequester,
    onSelect: (TrackOption) -> Unit,
    modifier: Modifier,
) {
    val selectedIdx = tracks.indexOfFirst { it.selected }.coerceAtLeast(0)
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ColumnSectionLabel(stringResource(R.string.player_tool_audio))
        if (tracks.isEmpty()) {
            MonoText(
                text = stringResource(R.string.player_no_tracks),
                style = MonoThemeTokens.typography.meta,
                color = MonoThemeTokens.colors.onSurfaceMuted,
                modifier = Modifier.padding(horizontal = MonoSidePanelDefaults.TextInset, vertical = 8.dp),
            )
        } else {
            tracks.forEachIndexed { idx, track ->
                val focusMod = if (focusFirst && idx == selectedIdx) Modifier.focusRequester(initialFocus) else Modifier
                MonoSidePanelRow(
                    text = track.displayLabel().westernDigits(),
                    checked = track.selected,
                    onClick = { onSelect(track) },
                    modifier = focusMod,
                )
            }
        }
    }
}

@Composable
private fun SubtitleTrackColumn(
    tracks: List<TrackOption>,
    focusFirst: Boolean,
    initialFocus: FocusRequester,
    onOff: () -> Unit,
    onSelect: (TrackOption) -> Unit,
    modifier: Modifier,
) {
    val selectedIdx = tracks.indexOfFirst { it.selected }
    val focusOff = focusFirst && selectedIdx < 0
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ColumnSectionLabel(stringResource(R.string.player_tool_subtitles))
        MonoSidePanelRow(
            text = stringResource(R.string.common_off),
            checked = selectedIdx < 0,
            onClick = onOff,
            modifier = if (focusOff) Modifier.focusRequester(initialFocus) else Modifier,
        )
        tracks.forEachIndexed { idx, track ->
            val label = if (!track.image) {
                track.displayLabel()
            } else {
                stringResource(R.string.player_image_track, track.displayLabel())
            }
            val focusMod = if (focusFirst && idx == selectedIdx) Modifier.focusRequester(initialFocus) else Modifier
            MonoSidePanelRow(
                text = label.westernDigits(),
                checked = track.selected,
                onClick = { onSelect(track) },
                modifier = focusMod,
            )
        }
    }
}

@Composable
private fun ColumnSectionLabel(text: String) {
    MonoText(
        text = text.uppercase(),
        style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.SemiBold),
        color = MonoThemeTokens.colors.onSurfaceMuted,
        maxLines = 1,
        modifier = Modifier.padding(horizontal = MonoSidePanelDefaults.TextInset, vertical = 6.dp),
    )
}

@Composable
private fun AudioSubtitlesFooter(
    subDelayMs: Int,
    showTiming: Boolean,
    onOpenSubtitleStyle: () -> Unit,
    onOpenTimingSync: () -> Unit,
    onOpenAddSubtitles: (() -> Unit)?,
) {
    val sep = stringResource(R.string.player_metadata_separator)
    val delayText = formatMonoSubDelay(subDelayMs).westernDigits()
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PanelFooterButton(
            label = stringResource(R.string.player_subtitle_style),
            icon = OwnTVIcon.TEXT_SIZE,
            onClick = onOpenSubtitleStyle,
        )
        if (showTiming) {
            PanelFooterButton(
                label = listOf(stringResource(R.string.player_subtitle_timing), delayText).joinToString(sep),
                icon = OwnTVIcon.CLOCK,
                onClick = onOpenTimingSync,
            )
        }
        if (onOpenAddSubtitles != null) {
            PanelFooterButton(
                label = stringResource(R.string.player_search_subtitles),
                icon = OwnTVIcon.SEARCH,
                onClick = onOpenAddSubtitles,
            )
        }
    }
}

@Composable
private fun PanelFooterButton(label: String, icon: OwnTVIcon, onClick: () -> Unit) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ink = if (focused) colors.onFocus else colors.onBackground
    Row(
        modifier = Modifier
            .clip(MonoThemeTokens.shapes.medium)
            .background(if (focused) colors.focusFill else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        OwnTVIcon(icon, tint = ink, modifier = Modifier.size(16.dp))
        MonoText(
            text = label,
            style = MonoThemeTokens.typography.meta.copy(
                fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
    }
}

@Composable
internal fun formatMonoSubDelay(ms: Int): String = when {
    ms == 0 -> stringResource(R.string.player_subtitle_delay_zero)
    ms > 0 -> stringResource(R.string.player_subtitle_delay_positive, ms / 1000.0)
    else -> stringResource(R.string.player_subtitle_delay_negative, -ms / 1000.0)
}
