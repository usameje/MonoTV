package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.R
import tv.own.owntv.features.settings.page.SettingsFact
import tv.own.owntv.features.shell.components.playbackDisplayName
import tv.own.owntv.player.PlaybackErrorLog
import tv.own.owntv.player.displayText
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.displayText
import tv.own.owntv.ui.format.formatBestDateTime
import tv.own.owntv.ui.shared.format.westernDigits
import androidx.compose.foundation.rememberScrollState
import tv.own.owntv.ui.components.rememberDialogFocusRestore

/** What went wrong while playing: a row for each entry, with its details beside the list. */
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
        val list = entries ?: return@StageFullPage
        if (list.isEmpty()) {
            StageSettingsNote(stringResource(R.string.settings_no_playback_errors), null)
            return@StageFullPage
        }
        StageSettingRow(
            icon = OwnTVIcon.TRASH,
            title = clearTitle,
            desc = null,
            value = null,
            onClick = { dialogFocus.value = clearFocus; confirmClear = true },
            modifier = Modifier.focusRequester(clearFocus),
            help = SettingHelp(clearTitle, about, okHint = R.string.common_clear),
        )
        StageSettingsHeading(stringResource(R.string.settings_playback_error_log), null)
        list.forEach { ErrorLogRow(it) }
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
private fun ErrorLogClearDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) = ConfirmDialog(
    title = stringResource(R.string.settings_clear_log_confirm),
    message = stringResource(R.string.settings_cannot_undo),
    onConfirm = onConfirm,
    onDismiss = onDismiss,
    confirmLabel = R.string.common_clear,
)

@Composable
private fun ErrorLogRow(entry: PlaybackErrorLog.Entry) {
    val context = LocalContext.current
    val dot = stringResource(R.string.content_epg_bits_separator)
    val kind = stringResource(
        when (entry.kind) {
            PlaybackErrorLog.Kind.ERROR -> R.string.settings_playback_kind_error
            PlaybackErrorLog.Kind.EVENT -> R.string.settings_playback_kind_event
            PlaybackErrorLog.Kind.REPORT -> R.string.settings_playback_kind_report
        },
    )
    val fallback = if (entry.kind == PlaybackErrorLog.Kind.ERROR) stringResource(R.string.player_playback_error) else kind
    val title = entry.reason?.displayText() ?: entry.legacyReason?.takeIf { it.isNotBlank() } ?: fallback
    val at = formatBestDateTime(context, "dMMM", entry.atMs)
    val details = listOfNotNull(
        listOfNotNull(
            entry.engine.playbackDisplayName(),
            stringResource(if (entry.live) R.string.settings_live else R.string.settings_vod),
            entry.mediaSpec()?.displayText() ?: entry.spec,
        ).joinToString(dot),
        entry.raw,
        stringResource(R.string.settings_device_details, entry.model, entry.android),
    ).joinToString("\n\n").westernDigits()
    SettingsFact(if (entry.kind == PlaybackErrorLog.Kind.ERROR) OwnTVIcon.WARNING else OwnTVIcon.INFO, title, listOf(kind, at).joinToString(dot), details)
}
