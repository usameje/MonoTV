package tv.own.owntv.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.R
import tv.own.owntv.features.settings.page.BadgeTone
import tv.own.owntv.features.settings.page.SettingsBadge
import tv.own.owntv.features.settings.page.SettingsInnerRow
import tv.own.owntv.features.shell.components.playbackDisplayName
import tv.own.owntv.player.PlaybackErrorLog
import tv.own.owntv.player.displayText as mediaDisplayText
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.displayText
import tv.own.owntv.ui.components.rememberDialogFocusRestore
import tv.own.owntv.ui.format.formatBestDateTime
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** What went wrong while playing: a row for each entry, with its details under it when opened. */
@Composable
internal fun ErrorLogScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var exported by remember { mutableStateOf<String?>(null) }
    var exportFailed by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val entries by produceState<List<PlaybackErrorLog.Entry>?>(initialValue = null, refresh) {
        value = withContext(Dispatchers.IO) { PlaybackErrorLog.read(context) }
    }
    val rows = remember { FocusRequester() }
    val export = remember { FocusRequester() }
    val clearFocus = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    val dialogFocus = rememberDialogFocusRestore(confirmClear, scrollState)
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { export.requestFocus() } }
    val about = stringResource(R.string.settings_playback_error_description_full)
    val exportTitle = stringResource(R.string.settings_export)
    val clearTitle = stringResource(R.string.settings_clear_log)
    StageFullPage(parents = emptyList(), title = stringResource(R.string.settings_playback_error_log), count = "", onBack = onBack, modifier = modifier, scroll = scrollState, rowsFocus = rows) {
        StageSettingRow(
            icon = OwnTVIcon.DOWNLOADS,
            title = exportTitle,
            desc = null,
            value = when {
                exportFailed -> SettingValue.Action(stringResource(R.string.settings_backup_export_error))
                else -> exported?.let { SettingValue.Action(stringResource(R.string.settings_backup_saved_to, it)) }
            },
            onClick = {
                scope.launch {
                    exported = withContext(Dispatchers.IO) { PlaybackErrorLog.export(context) }
                    exportFailed = exported == null
                }
            },
            modifier = Modifier.focusRequester(export),
            help = SettingHelp(exportTitle, exported?.let { stringResource(R.string.settings_backup_saved_to, it) } ?: about, okHint = R.string.settings_export),
        )
        ErrorLogList(
            entries = entries,
            about = about,
            clearTitle = clearTitle,
            clearFocus = clearFocus,
            onClear = { dialogFocus.value = clearFocus; confirmClear = true },
        )
    }
    if (confirmClear) {
        ErrorLogClearDialog(
            onConfirm = {
                confirmClear = false
                PlaybackErrorLog.clear(context)
                exported = null
                exportFailed = false
                dialogFocus.value = export
                refresh++
            },
            onDismiss = { confirmClear = false },
        )
    }
}

@Composable
private fun ErrorLogList(
    entries: List<PlaybackErrorLog.Entry>?,
    about: String,
    clearTitle: String,
    clearFocus: FocusRequester,
    onClear: () -> Unit,
) {
    val list = entries ?: return
    if (list.isEmpty()) {
        StageSettingsNote(stringResource(R.string.settings_no_playback_errors), null)
        return
    }
    StageSettingRow(
        icon = OwnTVIcon.TRASH,
        title = clearTitle,
        desc = null,
        value = null,
        onClick = onClear,
        modifier = Modifier.focusRequester(clearFocus),
        help = SettingHelp(clearTitle, about, okHint = R.string.common_clear),
    )
    StageSettingsHeading(stringResource(R.string.settings_playback_error_log), null)
    ErrorLogRows(list)
}

@Composable
internal fun ErrorLogRows(entries: List<PlaybackErrorLog.Entry>) {
    var open by remember(entries) { mutableStateOf<Int?>(null) }
    entries.forEachIndexed { index, entry ->
        ErrorLogRow(entry, open == index) { open = if (open == index) null else index }
    }
}

@Composable
private fun ErrorLogClearDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) = ConfirmDialog(
    title = stringResource(R.string.settings_clear_log_confirm),
    message = stringResource(R.string.settings_cannot_undo),
    onConfirm = onConfirm,
    onDismiss = onDismiss,
    confirmLabel = R.string.common_clear,
)

@Composable
private fun ErrorLogRow(entry: PlaybackErrorLog.Entry, open: Boolean, onToggle: () -> Unit) {
    val context = LocalContext.current
    val kind = stringResource(
        when (entry.kind) {
            PlaybackErrorLog.Kind.ERROR -> R.string.settings_playback_kind_error
            PlaybackErrorLog.Kind.EVENT -> R.string.settings_playback_kind_event
            PlaybackErrorLog.Kind.REPORT -> R.string.settings_playback_kind_report
        },
    )
    val tone = when (entry.kind) {
        PlaybackErrorLog.Kind.ERROR -> BadgeTone.BAD
        PlaybackErrorLog.Kind.EVENT -> BadgeTone.NEUTRAL
        PlaybackErrorLog.Kind.REPORT -> BadgeTone.ACCENT
    }
    val fallback = if (entry.kind == PlaybackErrorLog.Kind.ERROR) stringResource(R.string.player_playback_error) else kind
    val title = entry.reason?.displayText() ?: entry.legacyReason?.takeIf { it.isNotBlank() } ?: fallback
    val at = formatBestDateTime(context, "dMMM", entry.atMs)
    val logTitle = stringResource(R.string.settings_playback_error_log)
    val about = stringResource(R.string.settings_playback_error_description_full)
    SettingsInnerRow(
        icon = if (entry.kind == PlaybackErrorLog.Kind.ERROR) OwnTVIcon.WARNING else OwnTVIcon.INFO,
        title = title,
        line = at,
        value = null,
        onClick = onToggle,
        help = SettingHelp(
            logTitle,
            about,
            okHint = if (open) R.string.settings_log_close else R.string.settings_log_open,
        ),
        badge = SettingsBadge(kind, tone),
        below = if (open) { { focused -> ErrorLogDetails(entry, focused) } } else null,
        expanded = open,
    )
}

@Composable
private fun ErrorLogDetails(entry: PlaybackErrorLog.Entry, focused: Boolean) {
    val colors = MonoThemeTokens.colors
    val type = MonoThemeTokens.typography
    val spacing = MonoThemeTokens.spacing
    val dot = stringResource(R.string.content_epg_bits_separator)
    val bring = remember { BringIntoViewRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { bring.bringIntoView() }
    }
    val engine = listOfNotNull(
        entry.engine.playbackDisplayName(),
        stringResource(if (entry.live) R.string.settings_live else R.string.settings_vod),
    ).joinToString(dot).westernDigits()
    val media = (entry.mediaSpec()?.mediaDisplayText() ?: entry.spec)?.westernDigits()
    val raw = entry.raw?.westernDigits()
    val device = stringResource(R.string.settings_device_details, entry.model, entry.android).westernDigits()
    Column(Modifier.fillMaxWidth().padding(top = spacing.md).bringIntoViewRequester(bring)) {
        MonoText(
            stringResource(logAdvice(entry)),
            style = type.body,
            color = if (focused) colors.onFocus else colors.onBackground,
        )
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(
                Modifier.fillMaxWidth().padding(top = spacing.md)
                    .background(if (focused) colors.onFocus.copy(alpha = 0.10f) else colors.surfaceVariant, MonoThemeTokens.shapes.small)
                    .padding(spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                val ink = if (focused) colors.onFocus else colors.onBackground
                DetailLine(engine, ink)
                if (!media.isNullOrBlank()) DetailLine(media, ink)
                if (!raw.isNullOrBlank()) {
                    MonoText(raw, style = type.meta, color = ink, maxLines = 6, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Left)
                }
                DetailLine(device, ink)
            }
        }
    }
}

@Composable
private fun DetailLine(text: String, color: Color) = MonoText(
    text = text,
    style = MonoThemeTokens.typography.meta,
    color = color,
    textAlign = TextAlign.Left,
)
