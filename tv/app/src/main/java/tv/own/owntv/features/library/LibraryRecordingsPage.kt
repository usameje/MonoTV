package tv.own.owntv.features.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.RecordingEntity
import tv.own.owntv.core.download.RemoteFileRelay
import tv.own.owntv.core.download.isServerDownload
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.recording.RecordingRules
import tv.own.owntv.core.recording.SeriesRecording
import tv.own.owntv.core.storage.StorageAccess
import tv.own.owntv.features.downloads.fileSize
import tv.own.owntv.features.downloads.recordingWhen
import tv.own.owntv.features.home.timeLeftText
import tv.own.owntv.features.live.mono.rememberLiveMinute
import tv.own.owntv.features.recordings.RecordingsViewModel
import tv.own.owntv.features.recordings.recordedMinutes
import tv.own.owntv.features.recordings.recordingGroups
import tv.own.owntv.features.shell.ShellContentState
import tv.own.owntv.ui.components.LivePlate
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.EmptyState
import tv.own.owntv.ui.components.mono.MonoHint
import tv.own.owntv.ui.components.mono.MonoOptionsPanel
import tv.own.owntv.ui.components.mono.PanelAction
import tv.own.owntv.ui.components.mono.PanelPages

/** A row of the Recordings page. */
internal sealed interface RecordingRow {
    val key: String
    val title: String
}

/** A programme of which every showing is recorded; [next] is the showing already scheduled, if the guide has one yet. */
internal data class SeriesRow(val series: SeriesRecording, val next: RecordingEntity?) : RecordingRow {
    override val key = "series:${series.rule.id}"
    override val title get() = series.rule.title
}

internal data class RecordedRow(
    val recording: RecordingEntity,
    /** Finished, but the file is no longer on the drive. */
    val gone: Boolean,
) : RecordingRow {
    override val key = "recording:${recording.id}"
    override val title get() = recording.title

    /** A recording still being written is not playable: two readers on one growing file. */
    val playable get() = recording.status == RecordingStatus.COMPLETED && !gone
}

/**
 * What was, is and will be recorded. First come the programmes set to record every showing: one that is on every day
 * fills the drive with no end, and this is where it is stopped.
 */
@Composable
internal fun LibraryRecordingsPage(state: ShellContentState, host: LibraryPageHost, vm: RecordingsViewModel = koinViewModel()) {
    val external by vm.externalPlayerOn.collectAsStateWithLifecycle()
    val now by rememberLiveMinute()
    var held by remember { mutableStateOf<RecordingRow?>(null) }
    var deleting by remember { mutableStateOf<RecordingEntity?>(null) }
    val awayInPlayer = rememberExternalPlayerReturn(state)
    LibraryListPage(
        groups = rememberRecordingRows(vm),
        keyOf = RecordingRow::key,
        host = host,
        hintHidden = held != null || deleting != null,
        empty = { modifier, button ->
            EmptyState(
                stringResource(R.string.recording_card_empty_title), stringResource(R.string.recording_card_body), modifier, OwnTVIcon.RECORDINGS,
                stringResource(R.string.recording_open_guide), { state.onSelectSection(MainSection.EPG) }, Modifier.focusRequester(button), messageLines = 4,
            )
        },
    ) { item, modifier ->
        RecordingItem(item, now, modifier, onHold = { held = item }) {
            state.libraryKey = item.key
            vm.play(it) { if (external) awayInPlayer() else state.host.playback.openFullscreen(MainSection.DOWNLOADS) }
        }
    }
    held?.let { RecordingPanel(it, vm, onDelete = { r -> deleting = r }, onDismiss = { held = null }) }
    deleting?.let { r ->
        val remote = RemoteFileRelay.isRemote(r.filePath) || isServerDownload(r.filePath)
        val body = if (remote) R.string.files_delete_message else R.string.recording_delete_message
        DeleteDialog(r.title, stringResource(body), onDelete = { vm.delete(r) }, onDismiss = { deleting = null })
    }
}

@Composable
private fun rememberRecordingRows(vm: RecordingsViewModel): List<LibraryRow<RecordingRow>>? {
    val recordings by vm.rows.collectAsStateWithLifecycle()
    val series by vm.seriesRules.collectAsStateWithLifecycle()
    val missing by vm.missingFiles.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    return remember(recordings, series, missing, resources) {
        val all = recordings ?: return@remember null
        val rules = series.map { s ->
            SeriesRow(s, all.filter { it.ruleId == s.rule.id && it.status == RecordingStatus.SCHEDULED }.minByOrNull { it.startMs })
        }
        val first = LibraryRow<RecordingRow>("series", resources.getString(R.string.recording_group_series), rules)
        (listOf(first) + recordingGroups(all).map { (label, list) ->
            LibraryRow<RecordingRow>(list.first().status.name, resources.getString(label), list.map { RecordedRow(it, it.filePath in missing) })
        }).filter { it.items.isNotEmpty() }
    }
}

@Composable
private fun RecordingItem(item: RecordingRow, now: Long, modifier: Modifier, onHold: () -> Unit, onPlay: (RecordingEntity) -> Unit) {
    val recording = (item as? RecordedRow)?.takeIf { it.playable }?.recording
    val logo = when (item) {
        is SeriesRow -> item.series.channelLogoUrl
        is RecordedRow -> item.recording.channelIconUrl
    }
    LibraryListItem(
        title = item.title,
        line = recordingLine(item),
        onClick = { if (recording != null) onPlay(recording) else onHold() },
        onHold = onHold,
        modifier = modifier,
        hint = if (recording != null) MonoHint.WATCH else MonoHint(R.string.content_key_options),
        status = recordingStatus(item, now),
    ) { LivePlate(logo, 72.dp, 36.dp) }
}

/** "Sky Cinema · 95 minutes · 840.2 MB": the channel, and when it is on or how long it ran and what it takes up. */
@Composable
private fun recordingLine(item: RecordingRow): String = when (item) {
    is SeriesRow -> listOfNotNull(item.series.rule.channelName, item.next?.let { recordingWhen(it.programmeStartMs) })
    is RecordedRow -> buildList {
        val r = item.recording
        add(r.channelName)
        if (r.status == RecordingStatus.COMPLETED) add(recordedMinutes(r).let { pluralStringResource(R.plurals.recording_minutes, it, it) })
        else if (r.status != RecordingStatus.RECORDING) add(recordingWhen(r.programmeStartMs))
        if (r.bytes > 0) add(fileSize(r.bytes))
    }
}.joinToString(stringResource(R.string.content_epg_bits_separator))

/** How far a running one is, or why one never came to be — the reason in words, not a code. */
@Composable
private fun recordingStatus(item: RecordingRow, now: Long): RowStatus {
    if (item !is RecordedRow) return RowStatus(icon = OwnTVIcon.CALENDAR)
    val r = item.recording
    return when {
        item.gone -> RowStatus(stringResource(R.string.content_downloads_file_missing), OwnTVIcon.WARNING)
        r.status == RecordingStatus.RECORDING -> RowStatus(minutesLeft(now - r.startMs, r.stopMs - r.startMs)?.let { timeLeftText(it) }, progress = recordedPart(r, now))
        r.status == RecordingStatus.SCHEDULED -> RowStatus(icon = OwnTVIcon.CLOCK)
        r.status == RecordingStatus.FAILED || r.status == RecordingStatus.MISSED ->
            RowStatus(RecordingRules.displayTextOf(r.failure, LocalResources.current) ?: stringResource(R.string.recording_failed_unknown), OwnTVIcon.WARNING)
        else -> RowStatus()
    }
}

/** How much of the recording's window is over at [now], 0 to 1. */
internal fun recordedPart(r: RecordingEntity, now: Long): Float =
    ((now - r.startMs).toFloat() / (r.stopMs - r.startMs).coerceAtLeast(1L)).coerceIn(0f, 1f)

/** One action per state, never more than the state can honestly offer. */
@Composable
private fun RecordingPanel(item: RecordingRow, vm: RecordingsViewModel, onDelete: (RecordingEntity) -> Unit, onDismiss: () -> Unit) {
    val rows = when (item) {
        is SeriesRow -> listOf(action("stop", R.string.recording_stop_series, OwnTVIcon.CLOSE, onDismiss) { vm.stopSeries(item.series.rule) })
        is RecordedRow -> {
            val r = item.recording
            val delete = action("delete", R.string.common_delete, OwnTVIcon.TRASH, onDismiss) { onDelete(r) }
            when (r.status) {
                RecordingStatus.RECORDING -> listOf(action("stop", R.string.recording_stop, OwnTVIcon.REC_STOP, onDismiss) { vm.stop(r) }, delete)
                // Nothing to delete while it is only scheduled: there is no file yet, and Cancel means "do not do this".
                RecordingStatus.SCHEDULED -> listOf(action("cancel", R.string.recording_cancel, OwnTVIcon.CLOSE, onDismiss) { vm.cancel(r) })
                RecordingStatus.FAILED, RecordingStatus.MISSED -> listOf(action("retry", R.string.common_retry, OwnTVIcon.REFRESH, onDismiss) { vm.retry(r) }, delete)
                RecordingStatus.COMPLETED, RecordingStatus.CANCELLED -> listOf(delete)
            }
        }
    }
    val path = (item as? RecordedRow)?.recording?.filePath?.takeUnless { isServerDownload(it) || RemoteFileRelay.isRemote(it) }
    MonoOptionsPanel(item.title, PanelPages(rows), onDismiss, subtitle = path?.let(StorageAccess::folderLabel))
}

@Composable
private fun action(key: String, label: Int, icon: OwnTVIcon, onDismiss: () -> Unit, onClick: () -> Unit) =
    PanelAction(key, stringResource(label), icon) { onDismiss(); onClick() }
