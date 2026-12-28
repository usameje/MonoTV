package tv.own.owntv.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.matchName
import tv.own.owntv.core.live.ChannelVersion
import tv.own.owntv.core.live.LiveNames
import tv.own.owntv.features.live.LocalChannelNames
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.format.westernDigits

/** What a live channel adds to the options panel; null for a film or an episode. */
internal class LiveOptions(
    val sources: HudSources?,
    val favorite: Boolean,
    val onToggleFavorite: (() -> Unit)?,
    val recording: Boolean,
    val onRecord: (() -> Unit)?,
    val programmeEndMs: () -> Long? = { null },
)

/** One choice of a list in the options panel. */
private class PanelChoice(val text: String, val checked: Boolean, val onPick: () -> Unit)

/**
 * The options a viewer needs, in one small panel. A live channel: Sources · Favourite · Picture size · Record · Sleep timer.
 * A film or an episode: Speed · Quality · Picture size · Sleep timer.
 */
@Composable
internal fun PlayerOptionsPanel(
    player: PlaybackEngine,
    live: LiveOptions?,
    onDismiss: () -> Unit,
    startOpen: PlayerPill? = null,
) {
    val pills = if (live != null) {
        listOfNotNull(sourcesPill(live.sources, onDismiss), favoritePill(live), aspectPill(player), recordPill(live, onDismiss), sleepPill(live.programmeEndMs))
    } else {
        listOfNotNull(speedPill(player), qualityPill(player), aspectPill(player), sleepPill(programmeEndMs = { null }))
    }
    PlayerPillPanel(pills, onDismiss = onDismiss, startOpen = startOpen)
}

@Composable
private fun ChoiceList(title: String, choices: List<PanelChoice>, close: () -> Unit) {
    val first = remember { FocusRequester() }
    val focusIndex = remember { choices.indexOfFirst { it.checked }.coerceAtLeast(0) }
    UpwardTrackPopover(title, first, onDismiss = close) {
        choices.forEachIndexed { index, choice ->
            PopoverOptionRow(
                text = choice.text,
                checked = choice.checked,
                onClick = { choice.onPick(); close() },
                modifier = if (index == focusIndex) Modifier.focusRequester(first) else Modifier,
            )
        }
    }
}

@Composable
private fun speedPill(player: PlaybackEngine): PanelPill {
    val speed by player.speed.collectAsStateWithLifecycle()
    val title = stringResource(R.string.player_tool_speed)
    return PanelPill(
        PlayerPill.SPEED, title, formatSpeed(speed).westernDigits(), OwnTVIcon.CLOCK,
        list = { close ->
            ChoiceList(title, PLAYBACK_SPEEDS.map { PanelChoice(speedLabel(it), sameSpeed(it, speed)) { player.setSpeed(it) } }, close)
        },
    )
}

/** Null when the stream has only one quality: there is nothing to choose. */
@Composable
private fun qualityPill(player: PlaybackEngine): PanelPill? {
    val heights by player.videoQualities.collectAsStateWithLifecycle()
    val pick by player.videoQualityPick.collectAsStateWithLifecycle()
    if (heights.isEmpty()) return null
    val title = stringResource(R.string.player_tool_quality)
    return PanelPill(
        PlayerPill.QUALITY, title, qualityLabel(pick), OwnTVIcon.QUALITY,
        list = { close ->
            val choices = listOf<Int?>(null) + heights
            ChoiceList(title, choices.map { PanelChoice(qualityLabel(it), it == pick) { player.selectVideoQuality(it) } }, close)
        },
    )
}

@Composable
private fun qualityLabel(height: Int?): String =
    if (height == null) stringResource(R.string.settings_auto)
    else stringResource(R.string.settings_video_quality_lines, height).westernDigits()

@Composable
private fun aspectPill(player: PlaybackEngine): PanelPill {
    val mode by player.zoomMode.collectAsStateWithLifecycle()
    val title = stringResource(R.string.player_tool_aspect)
    return PanelPill(
        PlayerPill.ASPECT, title, stringResource(mode.labelRes).westernDigits(), OwnTVIcon.ASPECT,
        list = { close ->
            val choices = ZoomMode.entries.map { PanelChoice(stringResource(it.labelRes).westernDigits(), it == mode) { player.setZoomModeByUser(it) } }
            ChoiceList(title, choices, close)
        },
    )
}

@Composable
private fun favoritePill(live: LiveOptions): PanelPill? {
    val toggle = live.onToggleFavorite ?: return null
    return PanelPill(
        PlayerPill.FAVORITE,
        stringResource(R.string.player_tool_favorite),
        stringResource(if (live.favorite) R.string.common_on else R.string.common_off),
        OwnTVIcon.FAVORITE,
        iconFilled = live.favorite,
        onClick = toggle,
    )
}

/** Starting and stopping both leave the panel, so the picture and the recording badge are in view. */
@Composable
private fun recordPill(live: LiveOptions, onDismiss: () -> Unit): PanelPill? {
    val record = live.onRecord ?: return null
    return PanelPill(
        PlayerPill.RECORD,
        stringResource(if (live.recording) R.string.recording_stop else R.string.recording_record),
        stringResource(if (live.recording) R.string.common_on else R.string.common_off),
        if (live.recording) OwnTVIcon.REC_STOP else OwnTVIcon.REC,
        onClick = { onDismiss(); record() },
    )
}

/** The channel's other versions; the pill shows how many there are once they are read. */
@Composable
private fun sourcesPill(sources: HudSources?, onDismiss: () -> Unit): PanelPill? {
    if (sources == null) return null
    val versions by produceState<List<ChannelVersion>?>(null, sources.playingId) { value = sources.load() }
    val title = stringResource(R.string.player_tool_sources)
    return PanelPill(
        PlayerPill.SOURCES, title, versions?.size?.coerceAtLeast(1)?.toString()?.westernDigits().orEmpty(), OwnTVIcon.PLAYLIST,
        list = versions?.let { list -> { close -> SourceList(title, list, sources, close, onDismiss) } },
    )
}

@Composable
private fun SourceList(title: String, versions: List<ChannelVersion>, sources: HudSources, close: () -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    val names = LocalChannelNames.current
    val separator = stringResource(R.string.content_epg_bits_separator)
    val focusIndex = remember { versions.indexOfFirst { it.channel.id == sources.playingId }.coerceAtLeast(0) }
    UpwardTrackPopover(title, first, onDismiss = close) {
        if (versions.size <= 1) {
            PopoverOptionRow(stringResource(R.string.player_sources_none), checked = false, onClick = close, modifier = Modifier.focusRequester(first))
            return@UpwardTrackPopover
        }
        versions.forEachIndexed { index, version ->
            val playing = version.channel.id == sources.playingId
            val tags = listOfNotNull(version.measured, LiveNames.read(version.channel.matchName).tags.joinToString(separator))
            PopoverOptionRow(
                text = names.of(version.channel).name,
                line = listOfNotNull(version.categoryName?.let { LiveNames.read(it).name }, version.playlistName)
                    .filter { it.isNotBlank() }.distinct().joinToString(separator).ifEmpty { null },
                value = tags.filter { it.isNotEmpty() }.joinToString(separator).ifEmpty { null }?.westernDigits(),
                checked = playing,
                onClick = { onDismiss(); if (!playing) sources.onPick(version.channel) },
                modifier = if (index == focusIndex) Modifier.focusRequester(first) else Modifier,
            )
        }
    }
}
