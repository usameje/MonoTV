package tv.own.owntv.features.more

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.R
import tv.own.owntv.features.settings.mono.MonoActionPill
import tv.own.owntv.features.settings.mono.MonoActionRow
import tv.own.owntv.features.settings.mono.MonoSettingsNote
import tv.own.owntv.features.shell.components.playbackDisplayName
import tv.own.owntv.player.PlaybackErrorLog
import tv.own.owntv.player.displayText
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.displayText
import tv.own.owntv.ui.format.formatBestDateTime
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.settings.formatSettingsCount
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

@Composable
internal fun MonoErrorLogPane(
    setEntry: (() -> Boolean) -> Unit,
    onCountChanged: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var exportPath by remember { mutableStateOf<String?>(null) }
    var exportFailed by remember { mutableStateOf(false) }
    val entries by produceState<List<PlaybackErrorLog.Entry>?>(initialValue = null, refresh) {
        value = withContext(Dispatchers.IO) { PlaybackErrorLog.read(context) }
    }
    val exportFocus = remember { FocusRequester() }
    val firstRow = remember { FocusRequester() }
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing

    Column(Modifier.fillMaxSize().focusGroup()) {
        MonoErrorLogHeader(
            count = entries?.size ?: 0,
            hasEntries = !entries.isNullOrEmpty(),
            exportFocus = exportFocus,
            onExport = {
                scope.launch {
                    val path = withContext(Dispatchers.IO) { PlaybackErrorLog.export(context) }
                    exportPath = path
                    exportFailed = path == null
                }
            },
            onClear = {
                PlaybackErrorLog.clear(context)
                exportPath = null
                exportFailed = false
                refresh++
                onCountChanged()
                runCatching { exportFocus.requestFocus() }
            },
        )
        SideEffect { setEntry { runCatching { (if (entries.isNullOrEmpty()) exportFocus else firstRow).requestFocus() }.getOrDefault(false) } }
        MonoText(stringResource(R.string.settings_playback_error_description_full), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, modifier = Modifier.padding(top = spacing.xs))
        exportPath?.let { MonoText(stringResource(R.string.settings_backup_saved_to, it), style = MonoThemeTokens.typography.meta, color = colors.accent, modifier = Modifier.padding(top = spacing.xs)) }
        if (exportFailed) MonoText(stringResource(R.string.settings_backup_export_error), style = MonoThemeTokens.typography.meta, color = colors.error, modifier = Modifier.padding(top = spacing.xs))
        MonoErrorLogList(entries, firstRow, Modifier.padding(top = spacing.md).weight(1f))
    }
}

@Composable
private fun MonoErrorLogHeader(
    count: Int,
    hasEntries: Boolean,
    exportFocus: FocusRequester,
    onExport: () -> Unit,
    onClear: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.md), verticalAlignment = Alignment.CenterVertically) {
        MonoText(stringResource(R.string.settings_playback_error_log), style = MonoThemeTokens.typography.title, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
        MonoText(formatSettingsCount(count), style = MonoThemeTokens.typography.heading, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
        MonoActionPill(stringResource(R.string.settings_export), OwnTVIcon.DOWNLOADS, onExport, Modifier.focusRequester(exportFocus))
        if (hasEntries) {
            MonoActionPill(stringResource(R.string.settings_clear_log), OwnTVIcon.TRASH, onClear, danger = true)
        }
    }
}

@Composable
private fun MonoErrorLogList(
    entries: List<PlaybackErrorLog.Entry>?,
    firstRow: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val sep = stringResource(R.string.content_epg_bits_separator)
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    when {
        entries == null -> Unit
        entries.isEmpty() -> Box(modifier.fillMaxWidth()) { MonoSettingsNote(stringResource(R.string.settings_no_playback_errors), null) }
        else -> LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = spacing.xl)) {
            itemsIndexed(entries, key = { i, e -> "${i}_${e.atMs}" }, contentType = { _, _ -> "error_log_entry" }) { i, entry ->
                val (kindLabel, kindColor) = when (entry.kind) {
                    PlaybackErrorLog.Kind.ERROR -> stringResource(R.string.settings_playback_kind_error) to colors.error
                    PlaybackErrorLog.Kind.EVENT -> stringResource(R.string.settings_playback_kind_event) to colors.onSurfaceMuted
                    PlaybackErrorLog.Kind.REPORT -> stringResource(R.string.settings_playback_kind_report) to colors.accent
                }
                val kindBg = if (kindColor == colors.onSurfaceMuted) colors.surfaceVariant else kindColor.copy(alpha = 0.16f)
                MonoActionRow(
                    height = 64.dp,
                    focus = if (i == 0) firstRow else null,
                    onClick = {},
                    leading = {
                        Box(
                            Modifier.widthIn(min = 56.dp).background(kindBg, MonoThemeTokens.shapes.medium).padding(horizontal = spacing.sm, vertical = 2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            MonoText(kindLabel.uppercase(locale), style = MonoThemeTokens.typography.meta, color = kindColor, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    title = entry.reason?.displayText() ?: entry.legacyReason ?: entry.engine.playbackDisplayName(),
                    line = listOfNotNull(
                        entry.engine.playbackDisplayName(),
                        stringResource(if (entry.live) R.string.settings_live else R.string.settings_vod),
                        entry.mediaSpec()?.displayText() ?: entry.spec,
                    ).joinToString(sep),
                    trailing = {
                        MonoText(formatBestDateTime(context, "dMMM", entry.atMs).westernDigits(), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    extra = { focused ->
                        if (focused) {
                            entry.raw?.let { MonoText(it, style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = spacing.xs)) }
                            MonoText(stringResource(R.string.settings_device_details, entry.model, entry.android).westernDigits(), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                        }
                    },
                )
            }
        }
    }
}
