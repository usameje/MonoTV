package tv.own.owntv.features.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.download.DownloadDestination
import tv.own.owntv.core.settings.SettingsRepository.DownloadWatchChoice
import tv.own.owntv.core.storage.StorageAccess
import tv.own.owntv.features.downloads.DownloadsViewModel
import tv.own.owntv.features.downloads.gigabytes
import tv.own.owntv.features.downloads.volumeName
import tv.own.owntv.ui.components.BrowseMode
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.StorageBrowser
import tv.own.owntv.ui.components.mono.MonoOptionsPanel
import tv.own.owntv.ui.components.mono.MonoPanelHeading
import tv.own.owntv.ui.components.mono.PanelAction
import tv.own.owntv.ui.components.mono.PanelPages

/** Where downloads go now, in words. */
private class DownloadPlace(
    /** The server's folder or the volume's name. */
    val name: String,
    /** What stands beside the pill: the free space, or what is wrong. */
    val note: String?,
    /** The folder's path, or that the chosen one is missing and the app's own folder is in use. */
    val line: String?,
)

/** The Downloads page's pill with what it opens; true while something of it is open. */
@Composable
internal fun downloadOptions(vm: DownloadsViewModel, tools: LibraryTools): Boolean {
    val destination = koinInject<DownloadDestination>()
    val place = downloadPlace(vm, destination)
    var open by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    LibraryToolEffect(tools, stringResource(R.string.content_key_options), OwnTVIcon.GEAR, place.note) { open = true }
    if (open) {
        DownloadOptionsPanel(
            place, vm, destination,
            onPickFolder = { picking = true },
            onDismiss = { open = false },
        )
    }
    if (picking) {
        StorageBrowser(
            title = stringResource(R.string.settings_download_folder_title),
            mode = BrowseMode.FOLDER,
            onPick = { vm.setDownloadRoot(it.absolutePath); picking = false },
            onDismiss = { picking = false },
        )
    }
    return open || picking
}

@Composable
private fun downloadPlace(vm: DownloadsViewModel, destination: DownloadDestination): DownloadPlace {
    val context = LocalContext.current
    val storage by vm.storage.collectAsStateWithLifecycle()
    val root by vm.downloadRoot.collectAsStateWithLifecycle()
    val server by destination.locationLabel.collectAsStateWithLifecycle(initialValue = null)
    server?.let { label ->
        val name = label.ifEmpty { stringResource(R.string.files_folder_unavailable) }
        return DownloadPlace(name, name, null)
    }
    val missing = storage?.usingFallback == true
    val folder = root.takeUnless { missing }
    val volume = remember(folder) { volumeName(context, folder) }
    return DownloadPlace(
        name = volume ?: stringResource(R.string.download_to_device),
        note = if (missing) stringResource(R.string.content_downloads_reason_folder)
        else storage?.let { stringResource(R.string.library_free, gigabytes(it.freeBytes)) },
        line = if (missing) stringResource(R.string.content_storage_folder_fallback) else StorageAccess.folderLabel(folder),
    )
}

@Composable
private fun DownloadOptionsPanel(
    place: DownloadPlace,
    vm: DownloadsViewModel,
    destination: DownloadDestination,
    onPickFolder: () -> Unit,
    onDismiss: () -> Unit,
) {
    val watching by vm.downloadWatchChoice.collectAsStateWithLifecycle()
    val servers by destination.servers.collectAsStateWithLifecycle()
    val title = stringResource(R.string.content_downloads_options)
    val choices = DownloadWatchChoice.entries.map { choice ->
        PanelAction(choice.name, stringResource(choice.label), icon = null, checked = choice == watching) { vm.setDownloadWatchChoice(choice); onDismiss() }
    }
    val rows = listOf(
        PanelAction("folder", stringResource(R.string.library_save_to), OwnTVIcon.FOLDER, value = place.name) {
            onDismiss()
            destination.chooseLocation(onPickFolder)
        },
        PanelAction("watching", stringResource(R.string.content_download_watch_setting), OwnTVIcon.PLAY_CIRCLE, value = stringResource(watching.label), parts = choices) {},
        PanelAction("servers", stringResource(R.string.download_servers), OwnTVIcon.NETWORK, value = servers.size.takeIf { it > 0 }?.toString()) {
            onDismiss()
            destination.manage()
        },
    )
    MonoOptionsPanel(title, PanelPages(rows), onDismiss, header = { MonoPanelHeading(OwnTVIcon.DOWNLOADS, title, place.line) })
}

private val DownloadWatchChoice.label: Int
    get() = when (this) {
        DownloadWatchChoice.ASK -> R.string.content_download_watch_ask
        DownloadWatchChoice.PAUSE -> R.string.content_download_watch_pause
        DownloadWatchChoice.KEEP -> R.string.content_download_watch_keep
    }
