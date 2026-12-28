package tv.own.owntv.features.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.core.files.FileSort
import tv.own.owntv.core.files.LocalFile
import tv.own.owntv.core.files.RemoteFiles
import tv.own.owntv.core.settings.SettingsRepository

private val filesSpot = FilesSpot()

/** What one read of a folder is for. */
internal data class FolderRequest(val at: OpenFolder, val place: LibraryPlace, val sort: Pair<FileSort, Boolean>, val turn: Int)

/**
 * Which folder Files is in, what is on screen of it and where the focus goes. The folder on screen stays, focus and
 * all, until the next one is read. Made anew each time the page opens, while [spot] stays.
 */
@Stable
internal class FilesBrowser(
    private val settings: SettingsRepository,
    private val remote: RemoteFiles,
    private val spot: FilesSpot,
    private val scope: CoroutineScope,
) {
    var places by mutableStateOf<LibraryPlaces?>(null)
    var sort by mutableStateOf<Pair<FileSort, Boolean>?>(null)
    var turn by mutableIntStateOf(0)
        private set
    private var saved by mutableStateOf<OpenFolderPath?>(null)
    private var answered by mutableStateOf<FolderRequest?>(null)

    /** The folder on screen, and its list. */
    var shown by mutableStateOf<LoadedFolder?>(null)
        private set
    var list by mutableStateOf(LibraryListState())
        private set

    /** The folder that is open: where the page was, else the one saved last, else the first place. */
    val at: OpenFolder? by derivedStateOf {
        val all = places?.all.orEmpty()
        val last = saved
        when {
            all.isEmpty() || last == null -> null
            else -> spot.open?.takeIf { open -> all.any { it.key == open.place } } ?: folderAt(last.path, all) ?: OpenFolder(all.first().key)
        }
    }
    val request: FolderRequest? by derivedStateOf {
        val open = at
        val place = places?.all?.firstOrNull { it.key == open?.place }
        val order = sort
        if (open == null || place == null || order == null) null else FolderRequest(open, place, order, turn)
    }
    val fresh: Boolean get() = answered != null && answered == request

    /** A folder was asked for and takes the focus once it is there. */
    var arriving by mutableStateOf(false)
        private set
    val park = FocusPark()
    val chosenPlace = FocusRequester()
    val retryButton = FocusRequester()

    /** Whether the focus is on the button that asks for the permission; it goes when the files come. */
    var asking = false

    val canGoUp: Boolean get() = at?.trail?.isNotEmpty() == true

    suspend fun followSaved() = settings.filesFolder.collect { saved = OpenFolderPath(it) }

    suspend fun load(request: FolderRequest) {
        val before = shown
        val folder = loadFolder(request.at, request.place, request.sort, remote)
        if (before?.locked == true && !folder.locked && asking) await()
        if (before?.at != folder.at) list = spot.list(folder.at)
        else if (before.sort != folder.sort) list = spot.freshList(folder.at)
        shown = folder
        answered = request
    }

    fun open(folder: OpenFolder) {
        await()
        spot.open = folder
        val device = places?.all?.firstOrNull { it.key == folder.place } as? DevicePlace ?: return
        scope.launch { settings.setFilesFolder(device.at(folder.trail).path) }
    }

    fun openChild(folder: LocalFile) {
        shown?.at?.let { open(it.copy(trail = it.trail + folder.name)) }
    }

    /** Up to the folder this one is in, on this one. */
    fun goUp() {
        val from = at?.takeIf { it.trail.isNotEmpty() } ?: return
        val parent = from.copy(trail = from.trail.dropLast(1))
        spot.list(parent).focusedKey = from.trail.last()
        open(parent)
    }

    fun refresh() {
        turn++
    }

    /** After a folder that could not be read. */
    fun retry() {
        await()
        turn++
    }

    private fun await() {
        park.park()
        arriving = true
    }

    fun enterEmpty(): Boolean =
        (shown?.listing == null && runCatching { retryButton.requestFocus() }.getOrDefault(false)) ||
            runCatching { chosenPlace.requestFocus() }.getOrDefault(false)

    /** The folder asked for is on screen: the focus moves into it, unless the user took it elsewhere meanwhile. */
    suspend fun arrive() {
        if (!arriving || !fresh) return
        withFrameNanos { }
        if (park.waiting) {
            val names = shown?.files.orEmpty().map { it.name }
            val target = list.focusedKey?.takeIf { it in names } ?: names.firstOrNull()
            if (target == null || !list.focus(target, names.indexOf(target))) enterEmpty()
        }
        park.release()
        arriving = false
    }
}

/** The folder's path as saved; null when none was. */
private class OpenFolderPath(val path: String?)

@Composable
internal fun rememberFilesBrowser(settings: SettingsRepository): FilesBrowser {
    val scope = rememberCoroutineScope()
    val remote = koinInject<RemoteFiles>()
    val browser = remember { FilesBrowser(settings, remote, filesSpot, scope) }
    val places = rememberLibraryPlaces(settings, browser.turn)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { browser.refresh() }
    LaunchedEffect(places) { browser.places = places }
    LaunchedEffect(browser) { launch { browser.followSaved() }; settings.filesSort.collect { browser.sort = it } }
    LaunchedEffect(browser.request) { browser.request?.let { browser.load(it) } }
    return browser
}
