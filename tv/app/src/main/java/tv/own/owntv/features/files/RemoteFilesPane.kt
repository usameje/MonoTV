package tv.own.owntv.features.files

import android.graphics.Bitmap
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import java.io.IOException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.download.DownloadServerProfile
import tv.own.owntv.core.files.FileListing
import tv.own.owntv.core.files.FilePlaceKind
import tv.own.owntv.core.files.FilePlaces
import tv.own.owntv.core.files.FileSort
import tv.own.owntv.core.files.FileViewMode
import tv.own.owntv.core.categorylock.FileCategories
import tv.own.owntv.core.categorylock.PlaybackGate
import tv.own.owntv.core.customize.ItemCategory
import tv.own.owntv.core.files.FilesDownload
import tv.own.owntv.core.files.LocalFile
import tv.own.owntv.core.files.LocalFileKind
import tv.own.owntv.core.files.LocalFileProgressStore
import tv.own.owntv.core.files.RemoteFiles
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.stage.StagePopup
import tv.own.owntv.ui.stage.StagePopupButton
import tv.own.owntv.ui.stage.StagePopupIcon
import tv.own.owntv.ui.stage.StagePopupOption
import tv.own.owntv.ui.stage.StageSearchField
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.ui.theme.stageText

/** Where the server tab starts: an added folder, or a whole server when nothing was added. */
internal data class RemoteRoot(
    val name: String,
    val webdav: DownloadServerProfile,
    /** The WebDAV folder's path inside its server. */
    val webdavPath: List<String> = emptyList(),
)

/** The starting points of the server tab, from the profile's added folders on servers that are still there. */
internal fun remoteRoots(places: FilePlaces, webdav: List<DownloadServerProfile>): List<RemoteRoot> {
    val added = places.of(FilePlaceKind.WEBDAV).mapNotNull { place ->
        val server = webdav.firstOrNull { it.id == place.server } ?: return@mapNotNull null
        RemoteRoot(place.name, webdav = server, webdavPath = place.segments)
    }
    return added.ifEmpty { webdav.map { RemoteRoot(it.title, webdav = it) } }
}

/** Where the server tab is. Files is dropped while a file plays, so this lives as long as the app, not the screen. */
private class RemoteSpot {
    var rootIndex by mutableIntStateOf(-1)
    var trail by mutableStateOf(listOf<String>())
    var focusedPath by mutableStateOf<String?>(null)
}

private val remoteSpot = RemoteSpot()

private const val UP = "up:"

/** A finished folder load: which starting point and folders it is for, and the listing (null for the starting points). */
private data class RemoteLoaded(
    val rootIndex: Int,
    val trail: List<String>,
    val result: Result<Pair<FileListing, List<LocalFile>>>?,
)

/**
 * [load]'s answer for [key], keeping the last key's answer on screen until the new one is in: a list
 * that emptied between two folders dropped focus to the top of the screen for a moment. The second
 * value says whether the answer shown is [key]'s own; null from [load] leaves the last one in place.
 */
@Composable
internal fun <T : Any> rememberLoaded(key: Any?, load: suspend () -> T?): Pair<T?, Boolean> {
    val loaded by produceState<Pair<Any?, T>?>(null, key) { load()?.let { value = key to it } }
    return loaded?.second to (loaded?.first == key)
}

/**
 * An invisible stop for focus while one folder's list is swapped for another. Without it the focused
 * card is removed with the old list and focus falls to the tabs above for a frame, then drops back
 * into the list. Only focusable while parked, so the D-pad never lands on it.
 */
internal class FocusPark {
    var on by mutableStateOf(false)
        private set
    val requester = FocusRequester()

    fun park() {
        on = true
        if (!runCatching { requester.requestFocus() }.getOrDefault(false)) on = false
    }

    fun release() {
        on = false
    }
}

/** Scroll positions of folders left behind, so coming back shows each list exactly where it was. */
private val folderScroll = object : LinkedHashMap<String, Pair<Int, Int>>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Int, Int>>?) = size > 200
}

/**
 * The list and grid scroll states of the folder known as [key]: a folder seen before opens where it was
 * left, a new one at [start]. A new state per folder means the first frame of a folder is already in place.
 */
@Composable
internal fun rememberFolderScroll(key: String, start: Int): Pair<LazyListState, LazyGridState> {
    val list = remember(key) { folderScroll["$key|list"].let { LazyListState(it?.first ?: start, it?.second ?: 0) } }
    val grid = remember(key) { folderScroll["$key|grid"].let { LazyGridState(it?.first ?: start, it?.second ?: 0) } }
    DisposableEffect(list, grid) {
        onDispose {
            folderScroll["$key|list"] = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
            folderScroll["$key|grid"] = grid.firstVisibleItemIndex to grid.firstVisibleItemScrollOffset
        }
    }
    return list to grid
}

/** Scrolls to [index] only when it is off screen; a card already in view is focused where it stands. */
internal suspend fun revealFile(index: Int, grid: Boolean, listState: LazyListState, gridState: LazyGridState) {
    if (index < 0) return
    val visible = if (grid) gridState.layoutInfo.visibleItemsInfo.map { it.index } else listState.layoutInfo.visibleItemsInfo.map { it.index }
    if (index in visible) return
    if (grid) gridState.scrollToItem(index) else listState.scrollToItem(index)
    withFrameNanos { }
}

/**
 * Where the shown folder is, as one quiet line: "Internal storage › Movies › 2024". Not focusable:
 * the remote's Back goes up. A long path loses its start, never the folder you are in. Also holds
 * [park]'s invisible focus stop.
 */
@Composable
internal fun FolderPath(segments: List<String>, park: FocusPark, modifier: Modifier = Modifier) {
    val separator = if (LocalLayoutDirection.current == LayoutDirection.Ltr) "  ›  " else "  ‹  "
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.mpx), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(1.mpx).focusRequester(park.requester).focusProperties { canFocus = park.on }.focusable())
        if (segments.isEmpty()) return@Row
        OwnTVIcon(OwnTVIcon.FOLDER, StageColors.Muted, Modifier.size(22.mpx))
        val path = buildAnnotatedString {
            segments.forEachIndexed { index, name ->
                if (index > 0) withStyle(SpanStyle(color = StageColors.Muted.copy(alpha = 0.6f))) { append(separator) }
                withStyle(SpanStyle(color = if (index == segments.lastIndex) StageColors.Text else StageColors.Muted)) { append(name) }
            }
        }
        Text(path, style = stageText(19, 600), maxLines = 1, overflow = TextOverflow.StartEllipsis)
    }
}

/**
 * Files' WebDAV tab: the starting points, then a server's folders laid out exactly like a device
 * folder — the same cards, details, sort and view. Its files play with the server's sign-in and keep
 * their place like device files.
 */
@Composable
internal fun RemoteFilesPane(
    roots: List<RemoteRoot>,
    header: @Composable () -> Unit,
    active: Boolean,
    restoreFocus: Boolean,
    onRestored: () -> Unit,
    onEntryHook: ((() -> Boolean)?) -> Unit,
    onPlayWebdav: (DownloadServerProfile, FileListing, List<LocalFile>, LocalFile, Long, Long?) -> Unit,
    modifier: Modifier = Modifier,
    settings: SettingsRepository = koinInject(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val remote = koinInject<RemoteFiles>()
    val downloads = koinInject<FilesDownload>()
    val gate = koinInject<PlaybackGate>()
    val fileCategories = koinInject<FileCategories>()
    val downloadsAllowed by settings.activeDownloadsAllowed.collectAsStateWithLifecycle(true)
    val sort by settings.filesSort.collectAsStateWithLifecycle(FileSort.NAME to false)
    val view by settings.filesViewMode.collectAsStateWithLifecycle(FileViewMode.LIST)
    val profile by settings.activeProfileId.collectAsStateWithLifecycle(null)
    val progressStore = koinInject<LocalFileProgressStore>()
    val progressFlow = remember(profile) { profile?.let(progressStore::observe) ?: flowOf(emptyMap()) }
    val progress by progressFlow.collectAsStateWithLifecycle(emptyMap())
    val http = koinInject<okhttp3.OkHttpClient>()
    val media = remember { FilesMediaPreview(http) }

    // Where the tab is: a starting point and the folders opened inside it, or the list of starting points.
    val spot = remoteSpot
    var rootIndex by spot::rootIndex
    var trail by spot::trail
    val root = roots.getOrNull(rootIndex)
    var refresh by remember { mutableIntStateOf(0) }
    val (contents, contentsFresh) = rememberLoaded(listOf(root, trail, sort, refresh)) {
        val result = root?.let { at ->
            try {
                val listing = remote.webdav(at.webdav, at.webdavPath + trail)
                Result.success(listing to listing.visible(sort.first, sort.second))
            } catch (e: IOException) {
                Result.failure(e)
            }
        }
        RemoteLoaded(rootIndex.takeIf { root != null } ?: -1, trail, result)
    }
    // What is on screen: the last folder that finished loading, so the title, path and list change together.
    val shownIndex = if (contentsFresh || contents == null) rootIndex.takeIf { root != null } ?: -1 else contents.rootIndex
    val shownRoot = roots.getOrNull(shownIndex)
    val shownTrail = if (contentsFresh || contents == null) trail else contents.trail
    val listing = contents?.result?.getOrNull()
    var query by rememberSaveable(rootIndex, trail.size) { mutableStateOf("") }
    val entries = if (shownRoot == null) roots.mapIndexed { index, it -> LocalFile("root:$index", it.name, LocalFileKind.FOLDER) }
        else listing?.second.orEmpty().filter { it.name.contains(query.trim(), ignoreCase = true) }
    var focusedPath by spot::focusedPath
    var pendingFocus by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf<LocalFile?>(null) }
    var info by remember { mutableStateOf<LocalFile?>(null) }
    var resume by remember { mutableStateOf<Pair<LocalFile, Long>?>(null) }
    val headerFocus = remember { FocusRequester() }
    val fileFocus = remember { FocusRequester() }
    val previewOpenFocus = remember { FocusRequester() }
    val park = remember { FocusPark() }
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    // A folder being opened is focused only once its own list is on screen.
    val wanted = pendingFocus?.takeIf { contentsFresh } ?: focusedPath
    // Leaving a folder focuses it in its parent; a remote folder is known there by its name, not its address.
    val focusedIndex = entries.indexOfFirst { it.location == wanted || "$UP${it.name}" == wanted }
        .takeIf { it >= 0 } ?: if (entries.isEmpty()) -1 else 0
    val selected = entries.getOrNull(focusedIndex)
    var selectedArtwork by remember(selected) { mutableStateOf<Bitmap?>(null) }
    val (listState, gridState) = rememberFolderScroll(
        "WEBDAV:$shownIndex:${shownTrail.joinToString("/")}",
        (focusedIndex - 2).coerceAtLeast(0),
    )

    fun goUp() {
        park.park()
        if (trail.isNotEmpty()) {
            pendingFocus = UP + trail.last()
            trail = trail.dropLast(1)
        } else {
            pendingFocus = "root:$rootIndex"
            rootIndex = -1
        }
    }

    fun start(file: LocalFile, position: Long) {
        val at = root ?: return
        val shown = listing?.second ?: return
        onPlayWebdav(at.webdav, listing.first, shown, file, position, profile)
    }

    fun play(file: LocalFile) {
        val position = progressStore.resumePosition(progress, file)
        if (position == null || position <= 0) start(file, 0) else resume = file to position
    }

    fun open(file: LocalFile) {
        when {
            shownRoot == null -> { park.park(); pendingFocus = ""; rootIndex = file.location.removePrefix("root:").toInt(); trail = emptyList() }
            file.kind == LocalFileKind.FOLDER -> {
                park.park()
                pendingFocus = ""
                trail = trail + file.name
            }
            else -> play(file)
        }
    }

    BackHandler(enabled = active && root != null && menu == null && info == null && resume == null) {
        if (query.isNotBlank()) query = "" else goUp()
    }
    val currentEntryFocus by rememberUpdatedState(if (focusedIndex >= 0) fileFocus else headerFocus)
    DisposableEffect(onEntryHook, headerFocus) {
        onEntryHook {
            runCatching { currentEntryFocus.requestFocus() }.getOrDefault(false) ||
                runCatching { headerFocus.requestFocus() }.getOrDefault(false)
        }
        onDispose { onEntryHook(null) }
    }
    // A folder opened or left, or playback closed: focus lands on the remembered entry once the list is there.
    LaunchedEffect(active, restoreFocus, pendingFocus, contents, contentsFresh, rootIndex, view) {
        if (!active || !contentsFresh) return@LaunchedEffect
        if (!restoreFocus && pendingFocus == null) return@LaunchedEffect
        withFrameNanos { }
        revealFile(focusedIndex, view == FileViewMode.GRID, listState, gridState)
        if (runCatching { (if (focusedIndex >= 0) fileFocus else headerFocus).requestFocus() }.getOrDefault(false)) {
            park.release()
            pendingFocus = null
            if (restoreFocus) onRestored()
        }
    }

    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.mpx)) {
        Text(
            when {
                shownRoot == null -> stringResource(R.string.files_title)
                shownTrail.isEmpty() -> shownRoot.name
                else -> shownTrail.last()
            },
            modifier = Modifier.widthIn(max = 920.mpx), color = StageColors.Text, style = stageText(46, 800, (-1).mpxSp),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        header()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.mpx), verticalAlignment = Alignment.CenterVertically) {
            FolderPath(
                if (shownRoot == null) emptyList() else listOf(shownRoot.name) + shownTrail,
                park, Modifier.weight(1f).height(50.mpx),
            )
            if (shownRoot != null) StageSearchField(query, { query = it }, stringResource(R.string.common_search),
                // Inside a server the remote's Back goes up; an empty folder's focus waits here.
                Modifier.widthIn(max = 260.mpx).focusRequester(headerFocus))
        }
        when {
            contents?.result?.isFailure == true -> {
                Text(stringResource(R.string.files_folder_unavailable), color = StageColors.Muted, style = stageText(21, 500))
                StageButton(stringResource(R.string.common_retry), { refresh++ })
            }
            shownRoot != null && listing != null && entries.isEmpty() -> Text(
                if (query.isBlank()) stringResource(R.string.files_empty) else stringResource(R.string.search_nothing_found, query),
                color = StageColors.Muted, style = stageText(21, 500),
            )
            entries.isNotEmpty() -> {
                val grid = view == FileViewMode.GRID
                val card: @Composable (Int, LocalFile) -> Unit = { index, file ->
                    val badge = when {
                        file.kind == LocalFileKind.FOLDER -> null
                        progressStore.resumePosition(progress, file) != null -> stringResource(R.string.common_resume)
                        else -> null
                    }
                    FilesCard(
                        file, media, grid, selected = index == focusedIndex, badge = badge,
                        folderCover = null, onlineCovers = false,
                        onSelectedArtwork = { selectedArtwork = it },
                        onClick = { open(file) },
                        onLongClick = if (file.kind == LocalFileKind.FOLDER) null else { { menu = file } },
                        modifier = (if (index == focusedIndex) Modifier.focusRequester(fileFocus) else Modifier)
                            .focusProperties {
                                if (!grid || index % 3 == 2 || index == entries.lastIndex) {
                                    if (isLtr) right = previewOpenFocus else left = previewOpenFocus
                                }
                            }
                            .onFocusChanged { if (it.isFocused) focusedPath = file.location },
                    )
                }
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.mpx)) {
                    val cards = Modifier.weight(2.35f).focusProperties { onEnter = { runCatching { fileFocus.requestFocus() } } }.focusGroup()
                    val padding = PaddingValues(start = 4.mpx, end = 5.mpx, top = 7.mpx, bottom = 34.mpx)
                    if (grid) {
                        LazyVerticalGrid(GridCells.Fixed(3), cards, gridState, padding,
                            horizontalArrangement = Arrangement.spacedBy(14.mpx), verticalArrangement = Arrangement.spacedBy(14.mpx)) {
                            itemsIndexed(entries, key = { _, it -> it.location }) { index, file -> card(index, file) }
                        }
                    } else {
                        LazyColumn(cards, listState, padding, verticalArrangement = Arrangement.spacedBy(9.mpx)) {
                            itemsIndexed(entries, key = { _, it -> it.location }) { index, file -> card(index, file) }
                        }
                    }
                    if (selected != null) {
                        FilesDetails(
                            selected, media, sidecarSubtitles = listing?.first?.subtitlesFor(selected).orEmpty().isNotEmpty(),
                            audioArtwork = selectedArtwork,
                            onOpen = { open(selected) },
                            onActions = { menu = selected },
                            openFocus = previewOpenFocus,
                            fileFocus = fileFocus,
                            modifier = Modifier.weight(1f).padding(top = 7.mpx),
                        )
                    }
                }
            }
        }
    }
    menu?.let { file ->
        StagePopup(onDismiss = { menu = null }, icon = OwnTVIcon.VIDEO, title = file.title, width = 720.mpx) {
            StagePopupOption(stringResource(R.string.content_play), { menu = null; play(file) }, leading = { StagePopupIcon(OwnTVIcon.PLAY) })
            if (downloadsAllowed) StagePopupOption(stringResource(R.string.content_download), {
                menu = null
                val at = root
                scope.launch {
                    at?.webdav?.let { server ->
                        val category = fileCategories.ofPaths(listOf(file.location))[file.location]
                        gate.run(category ?: ItemCategory.Found(null)) { downloads.webdav(server, file) }
                    }
                }
            }, leading = { StagePopupIcon(OwnTVIcon.DOWNLOADS) })
            StagePopupOption(stringResource(R.string.player_tool_info), { menu = null; info = file }, leading = { StagePopupIcon(OwnTVIcon.INFO) })
        }
    }
    resume?.let { (file, position) ->
        StagePopup(
            onDismiss = { resume = null },
            icon = OwnTVIcon.HISTORY,
            title = stringResource(R.string.common_resume_prompt),
            width = 720.mpx,
            buttons = {
                StagePopupButton(stringResource(R.string.common_resume), { resume = null; start(file, position) })
                StagePopupButton(stringResource(R.string.common_start_over), { resume = null; start(file, 0) })
            },
        ) { Text(file.title, color = StageColors.Text, style = stageText(20, 500)) }
    }
    info?.let { file ->
        StagePopup(
            onDismiss = { info = null },
            icon = OwnTVIcon.VIDEO,
            title = file.title,
            width = 720.mpx,
            buttons = { StagePopupButton(stringResource(R.string.common_done), { info = null }) },
        ) {
            // The address has no sign-in in it.
            Text(file.location, color = StageColors.Text, style = stageText(20, 500))
            file.sizeBytes?.let { Text(Formatter.formatFileSize(context, it), color = StageColors.Muted, style = stageText(20, 500)) }
        }
    }
}
