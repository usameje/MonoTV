package tv.own.owntv.mobile.ui.screens.files

import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.koin.compose.koinInject
import tv.own.owntv.core.download.DownloadServerProfileStore
import tv.own.owntv.core.files.FileListing
import tv.own.owntv.core.files.FilePlaceKind
import tv.own.owntv.core.files.FilePlacePicker
import tv.own.owntv.core.files.FilePlaces
import tv.own.owntv.core.files.FilesDownload
import tv.own.owntv.core.files.FileSort
import tv.own.owntv.core.files.FileViewMode
import tv.own.owntv.core.files.LocalFile
import tv.own.owntv.core.files.LocalFileKind
import tv.own.owntv.core.files.LocalFileProgressStore
import tv.own.owntv.core.files.LocalFiles
import tv.own.owntv.core.files.labelRes
import tv.own.owntv.core.player.ExternalPlayerLauncher
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.storage.StorageAccess
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileBottomSheet
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.screens.library.VodTuner
import tv.own.owntv.mobile.ui.screens.settings.SheetText
import tv.own.owntv.mobile.ui.screens.settings.StageConfirmSheet
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageButton
import tv.own.owntv.mobile.ui.stage.StageButtonStyle
import tv.own.owntv.mobile.ui.stage.StageIcon
import tv.own.owntv.mobile.ui.stage.StageMenuItem
import tv.own.owntv.mobile.ui.stage.StageRadii
import tv.own.owntv.mobile.ui.stage.StageRow
import tv.own.owntv.mobile.ui.stage.StageSearchField
import tv.own.owntv.mobile.ui.stage.StageSegmented
import tv.own.owntv.mobile.ui.stage.StageSheetHeader
import tv.own.owntv.mobile.ui.stage.StageTool
import tv.own.owntv.mobile.ui.stage.stageClickable
import tv.own.owntv.mobile.ui.stage.stageText

private data class DocumentFolder(val uri: Uri, val name: String)

/** A starting folder of This device: a folder from the system picker ([tree]), or where server copies land (a document or a path). */
private data class DeviceRoot(val raw: String, val name: String, val tree: Boolean) {
    val folder: Uri? get() = if (tree) runCatching { LocalFiles.rootDocument(raw.toUri()) }.getOrNull() else raw.toUri()
}

/** A folder in the app's own storage is a path; everything else is a document. */
private suspend fun listFolder(context: android.content.Context, folder: Uri): FileListing =
    if (folder.scheme == null) LocalFiles.list(File(folder.path.orEmpty())) else LocalFiles.list(context.contentResolver, folder)
private data class FolderContents(val listing: FileListing, val entries: List<LocalFile>)

@Composable
internal fun FilesScreen(
    onPlayerOpened: () -> Unit,
    /** Adding a Jellyfin server from Manage folders: Settings' add-a-playlist page. */
    onAddPlaylist: () -> Unit,
    settings: SettingsRepository = koinInject(),
    tuner: VodTuner = koinInject(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalStagePalette.current
    val tree by settings.filesTree.collectAsStateWithLifecycle(null)
    val savedFolder by settings.filesFolder.collectAsStateWithLifecycle(null)
    val sort by settings.filesSort.collectAsStateWithLifecycle(FileSort.NAME to false)
    val view by settings.filesViewMode.collectAsStateWithLifecycle(FileViewMode.LIST)
    val profile by settings.activeProfileId.collectAsStateWithLifecycle(null)
    val sources = koinInject<tv.own.owntv.core.database.dao.SourceDao>()
    val musicSources by remember(profile) { sources.observeForProfile(profile ?: -1L) }.collectAsStateWithLifecycle(emptyList())
    val jellyfinSources = musicSources.filter { it.type == tv.own.owntv.core.model.SourceType.JELLYFIN && !it.password.isNullOrBlank() }
    var musicOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (musicOpen && jellyfinSources.isNotEmpty()) {
        JellyfinMusicScreen(jellyfinSources, tuner.player, { musicOpen = false }, { source, tracks, selected, position ->
            if (tuner.playJellyfinMusic(source, tracks, selected, position)) onPlayerOpened()
        }, Modifier.fillMaxSize())
        return
    }
    // Tabs: This device always; Jellyfin with a signed-in Jellyfin playlist; WebDAV with a saved server.
    val places by settings.activeFilePlaces.collectAsStateWithLifecycle(FilePlaces())
    val webdavServers by koinInject<DownloadServerProfileStore>().profiles.collectAsStateWithLifecycle()
    val picker = koinInject<FilePlacePicker>()
    FilePlacesSheet(onAddJellyfin = onAddPlaylist, picker = picker)
    val tabs = listOfNotNull(FilePlaceKind.DEVICE, FilePlaceKind.JELLYFIN.takeIf { jellyfinSources.isNotEmpty() },
        FilePlaceKind.WEBDAV.takeIf { webdavServers.isNotEmpty() })
    var tabName by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(FilePlaceKind.DEVICE.name) }
    val tab = FilePlaceKind.valueOf(tabName).takeIf { it in tabs } ?: FilePlaceKind.DEVICE
    val header: @Composable () -> Unit = { FilesTabs(tabs, tab, { tabName = it.name }, picker::open) }
    if (tab != FilePlaceKind.DEVICE) {
        RemoteFilesPane(
            kind = tab,
            roots = remoteRoots(tab, places, jellyfinSources, webdavServers),
            header = header,
            onOpenMusic = if (tab == FilePlaceKind.JELLYFIN) { { musicOpen = true } } else null,
            onPlayerOpened = onPlayerOpened,
        )
        return
    }
    // This device: the folder chosen with Change folder, the folders the profile added (lasting access
    // granted by the system picker; a path added on a television is not readable here), then the folder
    // files copied from a server land in — often the app's own storage, which no picker offers.
    var refresh by remember { mutableIntStateOf(0) }
    val downloads = koinInject<FilesDownload>()
    val copyFolder by produceState<String?>(null, refresh) { value = downloads.copyFolder() }
    val copyLabel = stringResource(R.string.content_downloads_title)
    val deviceRoots = (listOfNotNull(tree?.let { DeviceRoot(it, StorageAccess.folderLabel(it).orEmpty(), tree = true) }) +
        places.of(FilePlaceKind.DEVICE).filter { it.location.startsWith("content:") }.map { DeviceRoot(it.location, it.name, tree = true) } +
        listOfNotNull(copyFolder?.let { DeviceRoot(it, copyLabel, tree = false) }))
        .distinctBy { it.raw }
    var chosenRoot by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val savedRoot = remember(savedFolder) {
        runCatching { JSONArray(savedFolder).getJSONArray(0).getString(0) }.getOrNull()
    }
    val deviceRoot = deviceRoots.firstOrNull { it.raw == chosenRoot }
        ?: deviceRoots.firstOrNull { it.folder?.toString() == savedRoot }
        ?: deviceRoots.firstOrNull()
    val progressStore = koinInject<LocalFileProgressStore>()
    val progressFlow = remember(profile) { profile?.let(progressStore::observe) ?: flowOf(emptyMap()) }
    val progress by progressFlow.collectAsStateWithLifecycle(emptyMap())
    val playingPath by tuner.player.activeLocalFile.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(progressStore) { progressStore.prune() }
    var grantError by remember { mutableStateOf(false) }
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            scope.launch {
                val persisted = withContext(Dispatchers.IO) {
                    StorageAccess.persistAccess(context, uri) || StorageAccess.persistAccess(context, uri, readOnly = true)
                }
                grantError = !persisted
                if (persisted) {
                    settings.setFilesTree(uri.toString())
                    chosenRoot = uri.toString()
                    refresh++
                }
            }
        }
    }
    LifecycleResumeEffect(Unit) { refresh++; onPauseOrDispose { } }
    val access by produceState<DeviceRoot?>(null, deviceRoot, refresh) {
        value = withContext(Dispatchers.IO) {
            deviceRoot?.takeIf { if (it.tree) StorageAccess.hasTree(context, it.raw, readOnly = true) else !it.raw.startsWith('/') || File(it.raw).isDirectory }
        }
    }
    val root = remember(access) { access?.let { at -> at.folder?.let { DocumentFolder(it, at.name) } } }
    val folders = remember(root, savedFolder) { restoredFolders(root, savedFolder) }
    val current = folders.lastOrNull()
    val canWrite by produceState(false, deviceRoot, refresh) {
        value = withContext(Dispatchers.IO) {
            deviceRoot?.let { if (it.tree) StorageAccess.hasTree(context, it.raw) else !it.raw.startsWith('/') || File(it.raw).canWrite() } == true
        }
    }
    var query by remember(current) { mutableStateOf("") }
    val contents by key(current, sort, refresh) {
        produceState<Result<FolderContents>?>(null) {
            val folder = current ?: return@produceState
            value = try {
                val listing = listFolder(context, folder.uri)
                Result.success(FolderContents(listing, withContext(Dispatchers.IO) { listing.visible(sort.first, sort.second) }))
            } catch (e: IOException) {
                Result.failure(e)
            } catch (e: SecurityException) {
                Result.failure(e)
            } catch (e: IllegalArgumentException) {
                Result.failure(e)
            }
        }
    }
    val listing = contents?.getOrNull()
    var sorting by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<LocalFile?>(null) }
    var details by remember { mutableStateOf<LocalFile?>(null) }
    var resume by remember { mutableStateOf<Pair<LocalFile, Long>?>(null) }
    var pendingDelete by remember { mutableStateOf<LocalFile?>(null) }
    var deleteError by remember { mutableStateOf(false) }
    val entries = listing?.entries.orEmpty().filter { it.name.contains(query.trim(), ignoreCase = true) }

    fun openFolders(next: List<DocumentFolder>) {
        scope.launch {
            settings.setFilesFolder(JSONArray().apply {
                next.forEach { folder -> put(JSONArray().put(folder.uri.toString()).put(folder.name)) }
            }.toString())
        }
    }
    fun start(file: LocalFile, position: Long) {
        val loaded = listing ?: return
        scope.launch {
            tuner.playLocalFile(loaded.listing, loaded.entries, file, position, profile)
            onPlayerOpened()
        }
    }
    fun play(file: LocalFile) {
        val position = progressStore.resumePosition(progress, file)
        if (position == null) start(file, 0) else resume = file to position
    }

    BackHandler(enabled = (folders.size > 1 || query.isNotBlank()) && menu == null && details == null && !sorting && resume == null && pendingDelete == null) {
        if (query.isNotBlank()) query = "" else openFolders(folders.dropLast(1))
    }
    Column(Modifier.fillMaxSize()) {
        header()
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (deviceRoots.size > 1) deviceRoots.forEach { at ->
                StageTool(onClick = { chosenRoot = at.raw; openFolders(emptyList()) }, icon = MobileIcons.Folder, label = at.name,
                    on = at.raw == deviceRoot?.raw)
            }
            StageTool(
                onClick = { chooser.launch(tree?.toUri()) },
                icon = MobileIcons.Folder,
                label = stringResource(if (root == null) R.string.settings_backup_choose_folder_action else R.string.player_subtitle_folder_change),
            )
            if (current != null) {
                StageTool(onClick = { sorting = true }, icon = MobileIcons.Sort, value = stringResource(sort.first.labelRes),
                    trailingIcon = MobileIcons.KeyboardArrowDown, on = sorting)
                StageSegmented(
                    options = listOf(stringResource(R.string.settings_view_list), stringResource(R.string.settings_view_grid)),
                    selected = view.ordinal,
                    onSelect = { option ->
                        val next = FileViewMode.entries[option]
                        if (next != view) scope.launch { settings.setFilesViewMode(next) }
                    },
                    icons = listOf(MobileIcons.FormatListBulleted, MobileIcons.GridView),
                    iconOnly = true,
                )
            }
        }
        if (current != null) {
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 14.dp, top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (folders.size > 1) {
                    StageTool(onClick = { openFolders(folders.dropLast(1)) }, icon = MobileIcons.ArrowBack,
                        contentDescription = stringResource(R.string.common_back))
                } else {
                    Spacer(Modifier.size(6.dp))
                }
                Text(current.name, Modifier.weight(1f), style = stageText(16f, 800), color = palette.text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            StageSearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(R.string.common_search),
                onClear = { query = "" },
                clearLabel = stringResource(R.string.common_clear),
                modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 6.dp),
            )
        }
        when {
            grantError || (deviceRoot != null && root == null) || contents?.isFailure == true -> {
                FilesNote(stringResource(R.string.files_folder_unavailable))
                if (root != null) StageButton(onClick = { refresh++ }, text = stringResource(R.string.common_retry),
                    modifier = Modifier.padding(start = 14.dp, top = 10.dp))
            }
            listing != null && entries.isEmpty() -> FilesNote(
                if (query.isBlank()) stringResource(R.string.files_empty) else stringResource(R.string.search_nothing_found, query),
            )
            listing != null -> {
                val entry: @Composable (LocalFile) -> Unit = { file ->
                    val folder = file.kind == LocalFileKind.FOLDER
                    val folderCount by produceState<Int?>(null, file, refresh) {
                        if (folder) {
                            kotlinx.coroutines.delay(150)
                            value = try {
                                listFolder(context, file.location.toUri()).itemCount()
                            } catch (_: IOException) { null } catch (_: SecurityException) { null }
                        }
                    }
                    val badge = if (progressStore.resumePosition(progress, file) != null) stringResource(R.string.common_resume)
                        else folderCount?.let { java.text.NumberFormat.getIntegerInstance().format(it) }
                    val open = { if (folder) openFolders(folders + DocumentFolder(file.location.toUri(), file.name)) else play(file) }
                    val actions = if (folder) null else { { menu = file } }
                    if (view == FileViewMode.GRID) {
                        FileTile(file, badge, open, actions)
                    } else {
                        FileRow(file, badge ?: file.sizeBytes?.let { Formatter.formatFileSize(context, it) }, open, actions)
                    }
                }
                if (view == FileViewMode.GRID) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(135.dp),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) { gridItems(entries, key = { it.location }) { entry(it) } }
                } else {
                    LazyColumn(contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 24.dp)) {
                        items(entries, key = { it.location }) { entry(it) }
                    }
                }
            }
        }
    }
    if (sorting) {
        MobileBottomSheet(onDismissRequest = { sorting = false }) {
            StageSheetHeader(stringResource(R.string.content_epg_sort_button, stringResource(sort.first.labelRes)))
            FileSort.entries.forEach { choice ->
                StageMenuItem(stringResource(choice.labelRes), onClick = {
                    sorting = false
                    scope.launch { settings.setFilesSort(choice, sort.second) }
                }, checked = sort.first == choice)
            }
            listOf(R.string.files_sort_ascending to false, R.string.files_sort_descending to true).forEach { (label, descending) ->
                StageMenuItem(stringResource(label), onClick = {
                    sorting = false
                    scope.launch { settings.setFilesSort(sort.first, descending) }
                }, checked = sort.second == descending)
            }
        }
    }
    menu?.let { file ->
        MobileBottomSheet(onDismissRequest = { menu = null }, title = file.name) {
            StageSheetHeader(file.name)
            StageMenuItem(stringResource(R.string.content_play), onClick = { menu = null; play(file) }, icon = MobileIcons.PlayArrow)
            StageMenuItem(stringResource(R.string.content_epg_external_player), onClick = {
                menu = null
                ExternalPlayerLauncher(context).launchLocal(file)
            }, icon = MobileIcons.OpenInNew)
            StageMenuItem(stringResource(R.string.player_tool_info), onClick = { menu = null; details = file }, icon = MobileIcons.Info)
            if (file.location != playingPath) StageMenuItem(stringResource(R.string.common_delete), onClick = {
                menu = null
                if (canWrite) pendingDelete = file else chooser.launch(deviceRoot?.takeIf { it.tree }?.raw?.toUri())
            }, icon = MobileIcons.Delete, danger = true)
        }
    }
    resume?.let { (file, position) ->
        MobileBottomSheet(onDismissRequest = { resume = null }) {
            StageSheetHeader(stringResource(R.string.common_resume_prompt), subtitle = file.name)
            StageMenuItem(stringResource(R.string.common_resume), onClick = { resume = null; start(file, position) }, icon = MobileIcons.PlayArrow)
            StageMenuItem(stringResource(R.string.common_start_over), onClick = { resume = null; start(file, 0) }, icon = MobileIcons.Refresh)
        }
    }
    pendingDelete?.let { file ->
        StageConfirmSheet(
            title = stringResource(R.string.content_downloads_delete_title, file.name),
            text = stringResource(R.string.files_delete_message),
            confirm = stringResource(R.string.common_delete),
            confirmIcon = MobileIcons.Delete,
            danger = true,
            onConfirm = {
                scope.launch {
                    if (tuner.player.deleteLocalFile(file) { LocalFiles.delete(context.contentResolver, file) }) {
                        profile?.let { progressStore.deleted(it, file) }
                        refresh++
                    } else deleteError = true
                }
            },
            onDismiss = { pendingDelete = null },
        )
    }
    if (deleteError) {
        MobileBottomSheet(onDismissRequest = { deleteError = false }) {
            StageSheetHeader(stringResource(R.string.files_delete_failed))
            StageMenuItem(stringResource(R.string.common_ok), onClick = { deleteError = false }, icon = MobileIcons.Check)
        }
    }
    details?.let { file ->
        MobileBottomSheet(onDismissRequest = { details = null }, title = file.name) {
            StageSheetHeader(file.name)
            SheetText(folders.joinToString(separator = stringResource(R.string.content_epg_bits_separator)) { it.name })
            SheetText(file.sizeBytes?.let { Formatter.formatFileSize(context, it) })
            StageMenuItem(stringResource(R.string.common_ok), onClick = { details = null }, icon = MobileIcons.Check)
        }
    }
}

/** The line in place of a list: no files, nothing found, or a folder that cannot be read. */
@Composable
internal fun FilesNote(text: String) {
    Text(text, Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp), style = stageText(13f, 500),
        color = LocalStagePalette.current.muted)
}

/** A folder or file as a list row: its kind's glyph on the ink tile, the name, and the count, size or Resume under it. */
@Composable
internal fun FileRow(file: LocalFile, line: String?, onClick: () -> Unit, onActions: (() -> Unit)?) {
    val palette = LocalStagePalette.current
    StageRow(onClick = onClick, onLongClick = onActions, minHeight = 60.dp) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(palette.ink.copy(alpha = 0.06f)),
            contentAlignment = Alignment.Center,
        ) { FileArt(file, 20.dp) }
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(file.name, style = stageText(14f, 700), color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (line != null) Text(line, style = stageText(11.5f, 500), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onActions != null) {
            StageButton(onClick = onActions, icon = MobileIcons.MoreHoriz, style = StageButtonStyle.PLAIN, small = true)
        }
    }
}

/** A folder or file as a grid tile: the glyph on a 16:10 ink tile, then the name and the count, size or Resume. */
@Composable
internal fun FileTile(file: LocalFile, badge: String?, onClick: () -> Unit, onActions: (() -> Unit)?) {
    val palette = LocalStagePalette.current
    val interaction = remember { MutableInteractionSource() }
    Column(Modifier.stageClickable(interaction, onClick, onActions)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1.6f).clip(RoundedCornerShape(StageRadii.Still))
                .background(palette.ink.copy(alpha = 0.06f)),
            contentAlignment = Alignment.Center,
        ) { FileArt(file, 30.dp) }
        Text(file.name, Modifier.padding(top = 7.dp), style = stageText(12.5f, 700), color = palette.text,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (badge != null) Text(badge, style = stageText(11.5f, 500), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The kind's glyph; the server's picture over it when it has one (Jellyfin). */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.FileArt(file: LocalFile, glyph: androidx.compose.ui.unit.Dp) {
    StageIcon(file.icon(), glyph, LocalStagePalette.current.muted)
    file.artworkUrl?.let {
        coil3.compose.AsyncImage(model = it, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.matchParentSize())
    }
}

private fun LocalFile.icon() = when (kind) {
    LocalFileKind.FOLDER -> MobileIcons.Folder
    LocalFileKind.AUDIO -> MobileIcons.MusicNote
    else -> MobileIcons.Movie
}

private fun restoredFolders(root: DocumentFolder?, stored: String?): List<DocumentFolder> {
    if (root == null) return emptyList()
    if (stored == null) return listOf(root)
    val folders = runCatching {
        val array = JSONArray(stored)
        List(array.length()) { index ->
            val entry = array.getJSONArray(index)
            DocumentFolder(entry.getString(0).toUri(), entry.getString(1))
        }
    }.getOrNull()
    return folders?.takeIf { it.firstOrNull()?.uri == root.uri } ?: listOf(root)
}
