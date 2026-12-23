package tv.own.owntv.features.shell.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoMenuDivider
import tv.own.owntv.ui.components.mono.MonoMenuHeader
import tv.own.owntv.ui.components.mono.MonoMenuItem
import tv.own.owntv.ui.components.mono.MonoMenuPanel
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.stage.PlaylistMark
import tv.own.owntv.ui.stage.color
import java.text.NumberFormat

/**
 * Near-opaque Mono playlist switcher anchored beside the item that opened it.
 */
@Composable
fun StagePlaylistMenu(
    playlists: List<SourceEntity>,
    activeId: Long,
    pillLabel: String,
    pillBounds: Rect?,
    onSelect: (Long) -> Unit,
    onResync: () -> Unit,
    onDismiss: () -> Unit,
) {
    val channelDao = koinInject<ChannelDao>()
    val counts by produceState(emptyMap<Long, Int>(), playlists) {
        value = playlists.associate { it.id to runCatching { channelDao.countForSourceOnce(it.id) }.getOrDefault(0) }
    }
    val selectedFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { selectedFocus.requestFocus() }
    }
    BackHandler { onDismiss() }

    PlaylistPickerOverlay(
        playlists = playlists,
        counts = counts,
        activeId = activeId,
        pillLabel = pillLabel,
        pillBounds = pillBounds,
        selectedFocus = selectedFocus,
        onSelect = onSelect,
        onResync = onResync,
        onDismiss = onDismiss,
    )
}

@Composable
private fun PlaylistPickerOverlay(
    playlists: List<SourceEntity>,
    counts: Map<Long, Int>,
    activeId: Long,
    pillLabel: String,
    pillBounds: Rect?,
    selectedFocus: FocusRequester,
    onSelect: (Long) -> Unit,
    onResync: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val screen = LocalWindowInfo.current.containerSize.width
    val density = LocalDensity.current
    val beside = pillBounds != null && (pillBounds.center.x > screen / 2f) == rtl
    val menuTop = 58.dp
    Box(Modifier.fillMaxSize().background(colors.scrim)) {
        if (pillBounds != null && !beside) {
            HighlightedPlaylistPill(pillLabel, pillBounds)
        }
        val panelPadding = if (beside && pillBounds != null) {
            val startDp = with(density) { (if (rtl) screen - pillBounds.left else pillBounds.right).toDp() } + 14.dp
            val topDp = with(density) { pillBounds.top.toDp() }
            Modifier.padding(start = startDp, top = topDp, bottom = 16.dp)
        } else {
            Modifier.padding(top = menuTop, end = 56.dp, bottom = 16.dp)
        }
        MonoMenuPanel(
            Modifier
                .align(if (beside) Alignment.TopStart else Alignment.TopEnd)
                .then(panelPadding)
                .width(344.dp)
                .trapAllFocusExit()
                .focusGroup(),
        ) {
            MonoMenuHeader(
                title = stringResource(R.string.content_playlist_picker_title),
                subtitle = stringResource(R.string.content_playlist_picker_subtitle),
            )
            PlaylistMenuList(playlists, counts, activeId, selectedFocus, onSelect, onDismiss, Modifier.weight(1f, fill = false))
            MonoMenuDivider()
            MonoMenuItem(
                text = stringResource(R.string.settings_sources_resync_now_full),
                icon = OwnTVIcon.REFRESH,
                value = playlists.firstOrNull { it.id == activeId }?.name ?: stringResource(R.string.content_all_playlists),
                onClick = { onResync(); onDismiss() },
            )
        }
    }
}

@Composable
private fun PlaylistMenuList(
    playlists: List<SourceEntity>,
    counts: Map<Long, Int>,
    activeId: Long,
    selectedFocus: FocusRequester,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    Column(modifier.verticalScroll(rememberScrollState())) {
        MonoMenuItem(
            text = stringResource(R.string.content_all_playlists),
            icon = OwnTVIcon.LAYERS,
            checked = activeId <= 0,
            onClick = { onSelect(-1L); onDismiss() },
            modifier = if (activeId <= 0) Modifier.focusRequester(selectedFocus) else Modifier,
        )
        if (playlists.isNotEmpty()) MonoMenuDivider()
        playlists.forEach { source ->
            val current = source.id == activeId
            val mark = PlaylistMark.of(source.name, playlists.indexOf(source))
            MonoMenuItem(
                text = source.name,
                leading = { focused -> MonoPlaylistMarkBadge(mark, onFocusSurface = focused) },
                value = if (current) null else counts[source.id]?.let(numbers::format)?.westernDigits(),
                checked = current,
                onClick = { onSelect(source.id); onDismiss() },
                modifier = if (current) Modifier.focusRequester(selectedFocus) else Modifier,
            )
        }
    }
}

@Composable
private fun HighlightedPlaylistPill(label: String, bounds: Rect) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val density = LocalDensity.current
    Row(
        Modifier
            .offset { IntOffset(bounds.left.toInt(), bounds.top.toInt()) }
            .width(with(density) { bounds.width.toDp() })
            .height(34.dp)
            .background(colors.focusFill, MonoThemeTokens.shapes.medium)
            .padding(horizontal = spacing.md),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(OwnTVIcon.LAYERS, colors.onFocus, Modifier.size(16.dp))
        MonoText(
            text = label,
            style = MonoThemeTokens.typography.button,
            color = colors.onFocus,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        OwnTVIcon(OwnTVIcon.CHEVRON_DOWN, colors.onFocus, Modifier.size(16.dp))
    }
}

@Composable
private fun MonoPlaylistMarkBadge(mark: PlaylistMark, onFocusSurface: Boolean) {
    val colors = MonoThemeTokens.colors
    val badgeColor = if (onFocusSurface) colors.onFocus else mark.color
    Box(
        Modifier
            .height(20.dp)
            .defaultMinSize(minWidth = 26.dp)
            .border(1.5.dp, badgeColor, MonoThemeTokens.shapes.small)
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        MonoText(
            text = mark.text,
            style = MonoThemeTokens.typography.meta,
            color = badgeColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
