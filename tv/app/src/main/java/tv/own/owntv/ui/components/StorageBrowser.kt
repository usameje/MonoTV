package tv.own.owntv.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.own.owntv.R
import tv.own.owntv.core.storage.StorageAccess
import java.io.File
import tv.own.owntv.ui.components.mono.MonoActionPanel
import tv.own.owntv.ui.components.mono.MonoWindowButton
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.components.mono.MonoTextInputPanel
import tv.own.owntv.ui.shared.components.MonoSidePanelDivider
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults

enum class BrowseMode { FOLDER, FILE }

/** One directory's contents, already split and sorted off the main thread. */
private data class Listing(val folders: List<File>, val files: List<File>) {
    companion object { val EMPTY = Listing(emptyList(), emptyList()) }
}

/**
 * An in-app file/folder picker (the TV-safe replacement for SAF). In [BrowseMode.FOLDER] the user
 * navigates and taps "Use this folder"; in [BrowseMode.FILE] tapping a matching file picks it. Grabs
 * focus on open and after each navigation so the remote lands on the list immediately.
 */
@Composable
fun StorageBrowser(
    title: String,
    mode: BrowseMode,
    onPick: (File) -> Unit,
    onDismiss: () -> Unit,
    fileExtensions: Set<String>? = null,
) {
    val context = LocalContext.current
    val roots = remember { StorageAccess.storageRoots(context) }
    var current by remember { mutableStateOf<File?>(null) } // null = the roots list
    var hasAccess by remember { mutableStateOf(StorageAccess.hasStorageAccess(context)) }
    var refresh by remember { mutableIntStateOf(0) }
    var naming by remember { mutableStateOf(false) }
    val firstFocus = remember { FocusRequester() }

    // Re-check on resume — the settings screen returns no activity result.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) hasAccess = StorageAccess.hasStorageAccess(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Re-grab focus whenever the listing changes (open / navigate / refresh). Deferred a beat: the
    // clicked row is removed in the same recompose, and its focus teardown lands AFTER an immediate
    // request — which would leave focus on whatever sits behind the overlay.
    LaunchedEffect(current, hasAccess, refresh) {
        kotlinx.coroutines.delay(120)
        runCatching { firstFocus.requestFocus() }
    }

    val dir = current
    val listing = folderListing(dir, refresh, mode, fileExtensions)
    // Beside the browser, never inside it: the browser's focus trap would keep the cursor behind it.
    if (naming && dir != null) {
        MonoTextInputPanel(
            title = stringResource(R.string.setup_new_folder),
            initial = "",
            confirmLabel = stringResource(R.string.common_create),
            onConfirm = { name ->
                if (name.isNotBlank()) {
                    runCatching { File(dir, StorageAccess.sanitize(name)).mkdirs() }
                    refresh++
                    naming = false
                }
            },
            onDismiss = { naming = false },
            placeholder = stringResource(R.string.setup_folder_example),
            icon = OwnTVIcon.FOLDER,
        )
        return
    }
    MonoActionPanel(
        icon = OwnTVIcon.FOLDER,
        title = title,
        line = dir?.absolutePath ?: stringResource(R.string.setup_pick_location),
        // Back climbs a folder first.
        onDismiss = { if (current != null) current = current?.parentFile else onDismiss() },
        first = firstFocus,
        buttons = listOfNotNull(
            MonoWindowButton(stringResource(R.string.common_cancel), onDismiss),
            MonoWindowButton(stringResource(R.string.setup_new_folder), { naming = true }, icon = OwnTVIcon.ADD).takeIf { dir != null },
        ),
        scrollable = false,
    ) {
        // Above the list, not below it: below, the only way down to it was through every folder in the listing.
        // Above, it is a single Up from the first row, and the list still opens focused.
        if (mode == BrowseMode.FOLDER && dir != null) {
            MonoSidePanelItem(stringResource(R.string.setup_use_folder), { onPick(dir) }, icon = OwnTVIcon.CHECK)
            MonoSidePanelDivider()
        }
        LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MonoSidePanelDefaults.RowGap)) {
            if (dir == null) {
                if (!hasAccess) {
                    item {
                        BrowserRow(OwnTVIcon.SETTINGS, stringResource(R.string.setup_grant_storage_access), Modifier.focusRequester(firstFocus)) {
                            StorageAccess.openStoragePermissionSettings(context)
                        }
                    }
                }
                itemsIndexed(roots) { i, root ->
                    val m = if (i == 0 && hasAccess) Modifier.focusRequester(firstFocus) else Modifier
                    BrowserRow(OwnTVIcon.DOWNLOADS, root.displayLabel(), m) { current = root.file }
                }
            } else {
                item { BrowserRow(OwnTVIcon.BACK, stringResource(R.string.setup_from_current_folder), Modifier.focusRequester(firstFocus)) { current = dir.parentFile } }
                itemsIndexed(listing.folders) { _, f -> BrowserRow(OwnTVIcon.FOLDER, f.name) { current = f } }
                itemsIndexed(listing.files) { _, f -> BrowserRow(OwnTVIcon.PLAYLIST, f.name) { onPick(f) } }
            }
        }
    }
}

/**
 * listFiles() plus the per-child isDirectory/isFile stats are disk work: a USB drive with a large folder stalled
 * the frame. So it is read on IO; the first rows show at once either way, and the focus lands when the panel opens.
 */
@Composable
private fun folderListing(dir: File?, refresh: Int, mode: BrowseMode, fileExtensions: Set<String>?): Listing {
    val listing by produceState(Listing.EMPTY, dir, refresh, mode, fileExtensions) {
        value = Listing.EMPTY
        value = withContext(Dispatchers.IO) {
            val children = runCatching { dir?.listFiles()?.toList() }.getOrNull().orEmpty()
            Listing(
                folders = children.filter { it.isDirectory }.sortedBy { it.name.lowercase() },
                files = if (mode == BrowseMode.FILE) {
                    children.filter { it.isFile && (fileExtensions == null || it.extension.lowercase() in fileExtensions) }
                        .sortedBy { it.name.lowercase() }
                } else emptyList(),
            )
        }
    }
    return listing
}

@Composable
private fun StorageAccess.StorageRoot.displayLabel(): String = when (kind) {
    StorageAccess.RootKind.INTERNAL -> stringResource(R.string.content_storage_internal)
    StorageAccess.RootKind.REMOVABLE -> volumeName ?: stringResource(R.string.content_storage_removable)
    StorageAccess.RootKind.APP -> stringResource(R.string.content_storage_app)
}

@Composable
private fun BrowserRow(icon: OwnTVIcon, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    MonoSidePanelItem(text = label, onClick = onClick, modifier = modifier, icon = icon)
}
