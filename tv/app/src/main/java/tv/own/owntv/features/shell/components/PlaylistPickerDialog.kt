package tv.own.owntv.features.shell.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.features.settings.page.SettingsExplanation
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.shared.components.LocalSettledPanel
import tv.own.owntv.ui.shared.components.MonoSidePanelDivider
import tv.own.owntv.ui.shared.format.westernDigits
import java.text.NumberFormat

/**
 * Settled Mono playlist switcher at the end side.
 */
@Composable
fun StagePlaylistMenu(
    playlists: List<SourceEntity>,
    activeId: Long,
    onSelect: (Long) -> Unit,
    onResync: () -> Unit,
    onDismiss: () -> Unit,
) {
    val channelDao = koinInject<ChannelDao>()
    val counts by produceState(emptyMap<Long, Int>(), playlists) {
        value = playlists.associate { it.id to runCatching { channelDao.countForSourceOnce(it.id) }.getOrDefault(0) }
    }
    PlaylistPickerPanel(
        playlists = playlists,
        counts = counts,
        activeId = activeId,
        onSelect = onSelect,
        onResync = onResync,
        onDismiss = onDismiss,
    )
}

@Composable
internal fun PlaylistPickerPanel(
    playlists: List<SourceEntity>,
    counts: Map<Long, Int>,
    activeId: Long,
    onSelect: (Long) -> Unit,
    onResync: () -> Unit,
    onDismiss: () -> Unit,
) {
    val selectedFocus = remember { FocusRequester() }
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val separator = stringResource(R.string.content_epg_bits_separator)
    val allSelected = activeId <= 0L
    val currentKnown = allSelected || playlists.any { it.id == activeId }

    // The last row says at the end side what it does; the others, what the list is for.
    var onResyncRow by remember { mutableStateOf(false) }
    val active = playlists.firstOrNull { it.id == activeId }
    CompositionLocalProvider(LocalSettledPanel provides true) {
        MonoSidePanelHost(
            title = stringResource(R.string.content_playlist_picker_title),
            onBack = onDismiss,
            icon = OwnTVIcon.PLAYLIST,
            line = stringResource(R.string.content_playlist_picker_subtitle),
            initialFocus = selectedFocus,
            aside = if (!onResyncRow) null else ({
                SettingsExplanation(
                    icon = OwnTVIcon.REFRESH,
                    title = if (active == null) stringResource(R.string.settings_sources_resync_now_full) else stringResource(R.string.settings_sources_resync_title_full, active.name),
                    text = stringResource(R.string.settings_sources_resync_description).substringBefore('\n'),
                )
            }),
        ) {
            MonoSidePanelItem(
                text = stringResource(R.string.content_all_playlists),
                icon = OwnTVIcon.LAYERS,
                checked = allSelected,
                onClick = { onSelect(-1L); onDismiss() },
                modifier = if (allSelected || !currentKnown) Modifier.focusRequester(selectedFocus) else Modifier,
            )
            playlists.forEach { source ->
                val current = source.id == activeId
                MonoSidePanelItem(
                    text = source.name,
                    subtitle = playlistSubtitle(source.type, counts[source.id], numbers, separator),
                    checked = current,
                    onClick = { onSelect(source.id); onDismiss() },
                    modifier = if (current) Modifier.focusRequester(selectedFocus) else Modifier,
                )
            }
            MonoSidePanelDivider()
            MonoSidePanelItem(
                text = stringResource(R.string.settings_sources_resync_now_full),
                icon = OwnTVIcon.REFRESH,
                subtitle = stringResource(R.string.content_playlist_resync_line),
                modifier = Modifier.onFocusChanged { onResyncRow = it.isFocused },
                onClick = { onResync(); onDismiss() },
            )
        }
    }
}

@Composable
private fun playlistSubtitle(type: SourceType, count: Int?, numbers: NumberFormat, separator: String): String {
    val typeLabel = stringResource(sourceTypeLabel(type))
    if (count == null) return typeLabel
    val channels = pluralStringResource(R.plurals.sync_count_channels, count, numbers.format(count).westernDigits())
    // The words first: the line takes its direction from its first letter, and the type is a Latin name.
    return listOf(channels, typeLabel).joinToString(separator)
}

private fun sourceTypeLabel(type: SourceType): Int = when (type) {
    SourceType.XTREAM -> R.string.setup_xtream
    SourceType.M3U -> R.string.setup_m3u
    SourceType.STALKER -> R.string.setup_stalker_mac
    SourceType.JELLYFIN -> R.string.settings_sources_type_retired
    SourceType.LOCAL_BACKUP -> R.string.settings_sources_backup
}
