package tv.own.owntv.ui.components.mono.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.shared.components.MonoSidePanelDivider
import tv.own.owntv.ui.shared.components.MonoSidePanelRow
import tv.own.owntv.ui.shared.components.MonoTechBadge
import tv.own.owntv.ui.shared.format.westernDigits

/**
 * The open picker, if any. Subtitle style opens from the Subtitles panel and Back returns to it, its
 * "Subtitle style" row focused; [onClosed] gets the panel whose button takes the focus back.
 */
@Composable
internal fun PlayerPanels(
    panel: PlayerPanel?,
    tracks: MonoPlayerTracks,
    features: MonoPlayerFeatures,
    callbacks: MonoPlayerCallbacks,
    onPanel: (PlayerPanel) -> Unit,
    onClosed: (PlayerPanel) -> Unit,
) {
    var fromStyle by remember { mutableStateOf(false) }
    LaunchedEffect(panel) { if (panel == null) fromStyle = false }
    when (panel) {
        null -> Unit
        PlayerPanel.SUBTITLE_STYLE -> SubtitleStylePanel(onBack = {
            val step = playerBackStep(panel, styleSettingOpen = false, controlsVisible = true)
            if (step is PlayerBackStep.ToPanel) {
                fromStyle = true
                onPanel(step.panel)
            }
        })
        else -> PlayerTrackPanel(
            panel, tracks, features, callbacks,
            focusStyleRow = fromStyle && panel == PlayerPanel.SUBTITLES,
            onOpenStyle = { onPanel(PlayerPanel.SUBTITLE_STYLE) },
            onClosed = { onClosed(panel) },
        )
    }
}

/**
 * One picker as a side panel: its rows, the chosen one checked and focused first. Subtitles start with
 * Off and, when [MonoPlayerFeatures.subtitleStyle] is on, end with "Subtitle style" ([onOpenStyle]);
 * [focusStyleRow] focuses that row instead (coming back from the style panel). A row's badge is the app's
 * [MonoTechBadge], centred on the row. Choosing calls the host and closes; Back closes ([onClosed]).
 */
@Composable
internal fun PlayerTrackPanel(
    panel: PlayerPanel,
    tracks: MonoPlayerTracks,
    features: MonoPlayerFeatures,
    callbacks: MonoPlayerCallbacks,
    focusStyleRow: Boolean,
    onOpenStyle: () -> Unit,
    onClosed: () -> Unit,
) {
    val choice = when (panel) {
        PlayerPanel.SUBTITLES -> tracks.subtitles
        PlayerPanel.AUDIO -> tracks.audio
        PlayerPanel.QUALITY -> tracks.quality
        PlayerPanel.LANGUAGE -> tracks.language
        PlayerPanel.SUBTITLE_STYLE -> null
    } ?: return
    val title = when (panel) {
        PlayerPanel.AUDIO -> R.string.player_tool_audio
        PlayerPanel.QUALITY -> R.string.player_tool_quality
        PlayerPanel.LANGUAGE -> R.string.player_tool_trailer_language
        else -> R.string.player_tool_subtitles
    }
    val pick: (String?) -> Unit = { id ->
        when (panel) {
            PlayerPanel.SUBTITLES -> callbacks.onSubtitle(id)
            PlayerPanel.AUDIO -> id?.let(callbacks.onAudio)
            PlayerPanel.QUALITY -> id?.let(callbacks.onQuality)
            PlayerPanel.LANGUAGE -> id?.let(callbacks.onLanguage)
            PlayerPanel.SUBTITLE_STYLE -> Unit
        }
        onClosed()
    }
    val first = remember { FocusRequester() }
    MonoSidePanelHost(title = stringResource(title), onBack = onClosed, initialFocus = first, focusKey = focusStyleRow) {
        val subtitles = panel == PlayerPanel.SUBTITLES
        if (subtitles) {
            val off = choice.selectedId == null
            MonoSidePanelItem(
                text = stringResource(R.string.common_off), onClick = { pick(null) }, checked = off,
                modifier = if (off && !focusStyleRow) Modifier.focusRequester(first) else Modifier,
            )
        }
        choice.options.forEach { option ->
            val chosen = option.id == choice.selectedId
            TrackRow(option, chosen, if (chosen && !focusStyleRow) Modifier.focusRequester(first) else Modifier) { pick(option.id) }
        }
        if (subtitles && features.subtitleStyle) {
            MonoSidePanelDivider()
            MonoSidePanelItem(
                text = stringResource(R.string.player_subtitle_style),
                onClick = onOpenStyle,
                icon = OwnTVIcon.TEXT_SIZE,
                modifier = if (focusStyleRow) Modifier.focusRequester(first) else Modifier,
            )
        }
    }
}

/** One choice; its badge, if any, is the app's [MonoTechBadge] at the row's end, centred on it. */
@Composable
private fun TrackRow(option: MonoTrackOption, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val badge = option.badge
    if (badge == null) {
        MonoSidePanelItem(text = option.label.westernDigits(), onClick = onClick, checked = chosen, modifier = modifier)
    } else {
        MonoSidePanelRow(
            text = option.label.westernDigits(),
            onClick = onClick,
            checked = chosen,
            modifier = modifier,
            trailing = { tint: Color -> MonoTechBadge(badge, ink = tint) },
        )
    }
}
