package tv.own.owntv.features.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.files.FileSort
import tv.own.owntv.core.files.LocalFile
import tv.own.owntv.core.files.LocalFileProgress
import tv.own.owntv.core.files.LocalFileProgressStore
import tv.own.owntv.core.files.labelRes
import tv.own.owntv.core.player.ExternalPlayerLauncher
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoConfirmDialog
import tv.own.owntv.ui.components.mono.MonoOptionsPanel
import tv.own.owntv.ui.components.mono.MonoWindow
import tv.own.owntv.ui.components.mono.MonoWindowButton
import tv.own.owntv.ui.components.mono.PanelAction
import tv.own.owntv.ui.components.mono.PanelPages

/** Where the profile left its files. */
internal class FileProgress(val profile: Long?, private val saved: Map<String, LocalFileProgress>, private val store: LocalFileProgressStore) {
    /** Null when [file] starts from the beginning. */
    fun of(file: LocalFile): LocalFileProgress? =
        saved[file.location]?.takeIf { (store.resumePosition(saved, file) ?: 0L) > 0L }

    suspend fun forget(file: LocalFile) {
        profile?.let { store.deleted(it, file) }
    }
}

@Composable
internal fun rememberFileProgress(settings: SettingsRepository): FileProgress {
    val store = koinInject<LocalFileProgressStore>()
    val profile by settings.activeProfileId.collectAsStateWithLifecycle(null)
    val saved by remember(profile) { profile?.let(store::observe) ?: emptyFlow() }.collectAsStateWithLifecycle(emptyMap())
    LaunchedEffect(store) { store.prune() }
    return remember(profile, saved) { FileProgress(profile, saved, store) }
}

/** The page's pill, the order the files are in, and its panel; true while that is open. */
@Composable
internal fun fileSortTool(sort: Pair<FileSort, Boolean>?, settings: SettingsRepository, tools: LibraryTools): Boolean {
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    LibraryToolEffect(tools, sort?.let { stringResource(it.first.labelRes) }, OwnTVIcon.SORT) { open = true }
    if (!open || sort == null) return false
    val (by, descending) = sort
    val choose = { next: FileSort, down: Boolean ->
        open = false
        scope.launch { settings.setFilesSort(next, down) }
        Unit
    }
    val kinds = FileSort.entries.map { PanelAction(it.name, stringResource(it.labelRes), icon = null, checked = it == by) { choose(it, descending) } }
    val directions = listOf(false to R.string.files_sort_ascending, true to R.string.files_sort_descending).map { (down, label) ->
        PanelAction("down:$down", stringResource(label), icon = null, checked = down == descending) { choose(by, down) }
    }
    MonoOptionsPanel(stringResource(R.string.content_epg_sort_button, stringResource(by.labelRes)), PanelPages(kinds + directions), onDismiss = { open = false })
    return true
}

/** What hold OK offers for [file], and the questions that follow. */
@Composable
internal fun FileOptions(
    folder: LoadedFolder,
    file: LocalFile,
    progress: FileProgress,
    files: LibraryFilePlayer,
    settings: SettingsRepository,
    onExternal: () -> Unit,
    onGone: () -> Unit,
    onDismiss: () -> Unit,
) {
    var step by remember(file) { mutableStateOf(FileStep.OPTIONS) }
    val scope = rememberCoroutineScope()
    when (step) {
        FileStep.OPTIONS -> MonoOptionsPanel(
            file.name,
            PanelPages(fileActions(folder, file, progress, files, settings, onExternal, onDelete = { step = FileStep.DELETE }, onDismiss)),
            onDismiss,
            subtitle = folder.path.joinToString("/"),
        )
        FileStep.DELETE -> MonoConfirmDialog(
            icon = OwnTVIcon.TRASH,
            title = stringResource(R.string.content_downloads_delete_title, file.name),
            body = stringResource(R.string.files_delete_message),
            confirmLabel = stringResource(R.string.common_delete),
            onConfirm = {
                step = FileStep.LEAVING
                scope.launch {
                    if (files.delete(file)) {
                        progress.forget(file)
                        onGone()
                        onDismiss()
                    } else {
                        step = FileStep.FAILED
                    }
                }
            },
            onCancel = onDismiss,
            focusCancel = true,
        )
        // Asked and answered; the file is on its way out.
        FileStep.LEAVING -> Unit
        FileStep.FAILED -> MonoWindow(
            OwnTVIcon.WARNING, stringResource(R.string.files_delete_failed), file.name, onDismiss,
            listOf(MonoWindowButton(stringResource(R.string.common_ok), onDismiss, focused = true)),
        )
    }
}

private enum class FileStep { OPTIONS, DELETE, LEAVING, FAILED }

@Composable
private fun fileActions(
    folder: LoadedFolder,
    file: LocalFile,
    progress: FileProgress,
    files: LibraryFilePlayer,
    settings: SettingsRepository,
    onExternal: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
): List<PanelAction> {
    val context = LocalContext.current
    val playing by files.player.activeLocalFile.collectAsStateWithLifecycle()
    val downloads by settings.activeDownloadsAllowed.collectAsStateWithLifecycle(false)
    val server = folder.place as? ServerPlace
    val left = progress.of(file)
    return listOfNotNull(
        PanelAction("play", stringResource(if (left != null) R.string.common_resume else R.string.content_play), OwnTVIcon.PLAY) {
            onDismiss()
            files.play(folder, file, left?.positionMs ?: 0L, progress.profile)
        },
        PanelAction("again", stringResource(R.string.common_start_over), OwnTVIcon.REFRESH) { onDismiss(); files.play(folder, file, 0L, progress.profile) }
            .takeIf { left != null },
        PanelAction("external", stringResource(R.string.content_play_external_short), OwnTVIcon.EXTERNAL) {
            onDismiss()
            onExternal()
            ExternalPlayerLauncher(context).launchLocal(file)
        }.takeIf { server == null },
        server?.takeIf { downloads }?.let {
            PanelAction("download", stringResource(R.string.content_download), OwnTVIcon.DOWNLOADS) { onDismiss(); files.download(it, file) }
        },
        PanelAction("delete", stringResource(R.string.common_delete), OwnTVIcon.TRASH, onClick = onDelete)
            .takeIf { server == null && file.location != playing },
    )
}
