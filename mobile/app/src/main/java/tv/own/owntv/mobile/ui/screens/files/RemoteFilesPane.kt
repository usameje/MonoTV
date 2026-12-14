package tv.own.owntv.mobile.ui.screens.files

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.download.DownloadServerProfile
import tv.own.owntv.core.files.FileListing
import tv.own.owntv.core.files.FilePlaceKind
import tv.own.owntv.core.files.FilePlaces
import tv.own.owntv.core.files.FileSort
import tv.own.owntv.core.files.FileViewMode
import tv.own.owntv.core.files.FilesDownload
import tv.own.owntv.core.files.LocalFile
import tv.own.owntv.core.files.LocalFileKind
import tv.own.owntv.core.files.LocalFileProgressStore
import tv.own.owntv.core.files.RemoteFiles
import tv.own.owntv.core.files.labelRes
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileBottomSheet
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.screens.library.VodTuner
import tv.own.owntv.mobile.ui.screens.settings.SheetText
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageButton
import tv.own.owntv.mobile.ui.stage.StageMenuItem
import tv.own.owntv.mobile.ui.stage.StageSearchField
import tv.own.owntv.mobile.ui.stage.StageSegmented
import tv.own.owntv.mobile.ui.stage.StageSheetHeader
import tv.own.owntv.mobile.ui.stage.StageTool
import tv.own.owntv.mobile.ui.stage.stageText

/** Where a server tab starts: an added folder, or a whole server when nothing was added for that kind. */
internal data class RemoteRoot(
    val name: String,
    val jellyfin: SourceEntity? = null,
    val webdav: DownloadServerProfile? = null,
    /** The Jellyfin folder's item id; null = the account's libraries. */
    val jellyfinFolder: String? = null,
    /** The WebDAV folder's path inside its server. */
    val webdavPath: List<String> = emptyList(),
)

/** The starting points of a server tab, from the profile's added folders on servers that are still there. */
internal fun remoteRoots(kind: FilePlaceKind, places: FilePlaces, jellyfin: List<SourceEntity>, webdav: List<DownloadServerProfile>): List<RemoteRoot> =
    if (kind == FilePlaceKind.JELLYFIN) {
        val added = places.of(kind).mapNotNull { place ->
            val source = jellyfin.firstOrNull { it.url == place.server && it.username == place.user } ?: return@mapNotNull null
            RemoteRoot(place.name, jellyfin = source, jellyfinFolder = place.location)
        }
        added.ifEmpty { jellyfin.map { RemoteRoot(it.name, jellyfin = it) } }
    } else {
        val added = places.of(kind).mapNotNull { place ->
            val server = webdav.firstOrNull { it.id == place.server } ?: return@mapNotNull null
            RemoteRoot(place.name, webdav = server, webdavPath = place.segments)
        }
        added.ifEmpty { webdav.map { RemoteRoot(it.title, webdav = it) } }
    }

/**
 * Files' Jellyfin and WebDAV tabs: the starting points, then a server's folders laid out like a folder
 * on this phone — the same rows, sort and view. Jellyfin items play and report like films from Movies;
 * WebDAV files play with the server's sign-in and keep their place like files on the phone.
 */
@Composable
internal fun RemoteFilesPane(
    kind: FilePlaceKind,
    roots: List<RemoteRoot>,
    header: @Composable () -> Unit,
    onOpenMusic: (() -> Unit)?,
    onPlayerOpened: () -> Unit,
    settings: SettingsRepository = koinInject(),
    tuner: VodTuner = koinInject(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val remote = koinInject<RemoteFiles>()
    val downloads = koinInject<FilesDownload>()
    val downloadsAllowed by settings.activeDownloadsAllowed.collectAsStateWithLifecycle(true)
    val sort by settings.filesSort.collectAsStateWithLifecycle(FileSort.NAME to false)
    val view by settings.filesViewMode.collectAsStateWithLifecycle(FileViewMode.LIST)
    val profile by settings.activeProfileId.collectAsStateWithLifecycle(null)
    val progressStore = koinInject<LocalFileProgressStore>()
    val progressFlow = remember(profile) { profile?.let(progressStore::observe) ?: flowOf(emptyMap()) }
    val progress by progressFlow.collectAsStateWithLifecycle(emptyMap())

    // Where the tab is: a starting point and the folders opened inside it (id, name), or the list of starting points.
    var rootIndex by rememberSaveable(kind) { mutableIntStateOf(-1) }
    // Saved, so coming back from the player opens the folder that was playing, not the top of the server.
    var trail by rememberSaveable(kind, stateSaver = TrailSaver) { mutableStateOf(listOf<Pair<String, String>>()) }
    val root = roots.getOrNull(rootIndex)
    var refresh by remember { mutableIntStateOf(0) }
    // Back from the player: Jellyfin's resume points may have moved, so the folder is read again.
    LifecycleResumeEffect(root) { if (root?.jellyfin != null) refresh++; onPauseOrDispose { } }
    val contents by key(root, trail, sort, refresh) {
        produceState<Result<Pair<FileListing, List<LocalFile>>>?>(null) {
            val at = root ?: return@produceState
            value = try {
                val listing = when {
                    at.jellyfin != null -> remote.jellyfin(at.jellyfin, trail.lastOrNull()?.first ?: at.jellyfinFolder)
                    at.webdav != null -> remote.webdav(at.webdav, at.webdavPath + trail.map { it.first })
                    else -> throw IOException("No server")
                }
                Result.success(listing to listing.visible(sort.first, sort.second))
            } catch (e: IOException) {
                Result.failure(e)
            }
        }
    }
    val listing = contents?.getOrNull()
    var query by rememberSaveable(rootIndex, trail.size) { mutableStateOf("") }
    val entries = if (root == null) roots.mapIndexed { index, it -> LocalFile("root:$index", it.name, LocalFileKind.FOLDER) }
        else listing?.second.orEmpty().filter { it.name.contains(query.trim(), ignoreCase = true) }
    var sorting by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<LocalFile?>(null) }
    var info by remember { mutableStateOf<LocalFile?>(null) }
    var resume by remember { mutableStateOf<Pair<LocalFile, Long>?>(null) }

    fun goUp() {
        if (trail.isNotEmpty()) trail = trail.dropLast(1) else rootIndex = -1
    }

    fun start(file: LocalFile, position: Long) {
        val at = root ?: return
        val loaded = listing ?: return
        scope.launch {
            val opened = when {
                at.jellyfin != null -> tuner.playJellyfinFiles(at.jellyfin, loaded.second, file, position)
                at.webdav != null -> tuner.playWebdavFile(loaded.first, loaded.second, file, position, profile, remote.webdavHeaders(at.webdav)) { subtitle ->
                    remote.webdavSidecar(at.webdav, subtitle, File(context.cacheDir, "webdav_subtitles"))
                }
                else -> false
            }
            if (opened) onPlayerOpened()
        }
    }

    fun play(file: LocalFile) {
        val position = file.resumeMs ?: progressStore.resumePosition(progress, file)
        if (position == null || position <= 0) start(file, 0) else resume = file to position
    }

    fun open(file: LocalFile) {
        when {
            root == null -> { rootIndex = file.location.removePrefix("root:").toInt(); trail = emptyList() }
            file.kind == LocalFileKind.FOLDER -> trail = trail + ((RemoteFiles.jellyfinId(file) ?: file.name) to file.name)
            else -> play(file)
        }
    }

    BackHandler(enabled = root != null && menu == null && info == null && resume == null && !sorting) {
        if (query.isNotBlank()) query = "" else goUp()
    }
    Column(Modifier.fillMaxSize()) {
        header()
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 14.dp, top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (root != null) {
                StageTool(onClick = ::goUp, icon = MobileIcons.ArrowBack, contentDescription = stringResource(R.string.common_back))
            } else {
                Spacer(Modifier.size(6.dp))
            }
            Text(
                when {
                    root == null -> stringResource(R.string.files_title)
                    trail.isEmpty() -> root.name
                    else -> trail.last().second
                },
                Modifier.weight(1f), style = stageText(16f, 800), color = LocalStagePalette.current.text,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (root == null && onOpenMusic != null) {
                StageTool(onClick = onOpenMusic, icon = MobileIcons.MusicNote, label = stringResource(R.string.jellyfin_music))
            }
            if (root != null) {
                StageTool(onClick = { sorting = true }, icon = MobileIcons.Sort, contentDescription = stringResource(sort.first.labelRes), on = sorting)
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
        if (root != null) {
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
            contents?.isFailure == true -> {
                FilesNote(stringResource(R.string.files_folder_unavailable))
                StageButton(onClick = { refresh++ }, text = stringResource(R.string.common_retry), modifier = Modifier.padding(start = 14.dp, top = 10.dp))
            }
            root != null && listing != null && entries.isEmpty() -> FilesNote(
                if (query.isBlank()) stringResource(R.string.files_empty) else stringResource(R.string.search_nothing_found, query),
            )
            entries.isNotEmpty() -> {
                val entry: @Composable (LocalFile) -> Unit = { file ->
                    val folder = file.kind == LocalFileKind.FOLDER
                    val resumable = !folder && (file.resumeMs ?: progressStore.resumePosition(progress, file)) != null
                    val badge = if (resumable) stringResource(R.string.common_resume) else null
                    val actions = if (folder) null else { { menu = file } }
                    if (view == FileViewMode.GRID && root != null) {
                        FileTile(file, badge, { open(file) }, actions)
                    } else {
                        FileRow(file, badge ?: file.sizeBytes?.let { Formatter.formatFileSize(context, it) }, { open(file) }, actions)
                    }
                }
                if (view == FileViewMode.GRID && root != null) {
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
        MobileBottomSheet(onDismissRequest = { menu = null }, title = file.title) {
            StageSheetHeader(file.title)
            StageMenuItem(stringResource(R.string.content_play), onClick = { menu = null; play(file) }, icon = MobileIcons.PlayArrow)
            if (downloadsAllowed) StageMenuItem(stringResource(R.string.content_download), onClick = {
                menu = null
                val at = root
                scope.launch {
                    at?.jellyfin?.let { downloads.jellyfin(it, file) }
                    at?.webdav?.let { downloads.webdav(it, file) }
                }
            }, icon = MobileIcons.Download)
            StageMenuItem(stringResource(R.string.player_tool_info), onClick = { menu = null; info = file }, icon = MobileIcons.Info)
        }
    }
    resume?.let { (file, position) ->
        MobileBottomSheet(onDismissRequest = { resume = null }) {
            StageSheetHeader(stringResource(R.string.common_resume_prompt), subtitle = file.title)
            StageMenuItem(stringResource(R.string.common_resume), onClick = { resume = null; start(file, position) }, icon = MobileIcons.PlayArrow)
            StageMenuItem(stringResource(R.string.common_start_over), onClick = { resume = null; start(file, 0) }, icon = MobileIcons.Refresh)
        }
    }
    info?.let { file ->
        MobileBottomSheet(onDismissRequest = { info = null }, title = file.title) {
            StageSheetHeader(file.title)
            // A Jellyfin entry has no address worth showing; a WebDAV file's has no sign-in in it.
            if (!file.isJellyfin) SheetText(file.location)
            SheetText(file.sizeBytes?.let { Formatter.formatFileSize(context, it) })
            StageMenuItem(stringResource(R.string.common_ok), onClick = { info = null }, icon = MobileIcons.Check)
        }
    }
}

/** A folder trail as one flat list of id, name, id, name… — the form a saved state can hold. */
private val TrailSaver = androidx.compose.runtime.saveable.listSaver<List<Pair<String, String>>, String>(
    save = { trail -> trail.flatMap { listOf(it.first, it.second) } },
    restore = { flat -> flat.chunked(2) { it[0] to it[1] } },
)
