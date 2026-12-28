package tv.own.owntv.features.library

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.own.owntv.core.files.FileListing
import tv.own.owntv.core.files.FileSort
import tv.own.owntv.core.files.LocalFile
import tv.own.owntv.core.files.LocalFiles
import tv.own.owntv.core.files.RemoteFiles

/** Which folder Files is in, and each folder's list as it was left. Lives as long as the app: the page goes while a file plays. */
@Stable
internal class FilesSpot {
    var open by mutableStateOf<OpenFolder?>(null)
    private val lists = object : LinkedHashMap<OpenFolder, LibraryListState>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<OpenFolder, LibraryListState>?) = size > FOLDERS_KEPT
    }

    fun list(folder: OpenFolder): LibraryListState = lists.getOrPut(folder) { LibraryListState() }

    /** [folder]'s list from the top again. */
    fun freshList(folder: OpenFolder): LibraryListState = LibraryListState().also { lists[folder] = it }

    private companion object {
        const val FOLDERS_KEPT = 100
    }
}

/** A folder that was read, with its [files] in order; [listing] is null when it could not be. */
internal class LoadedFolder(
    val at: OpenFolder,
    val place: LibraryPlace,
    val sort: Pair<FileSort, Boolean>,
    val listing: FileListing?,
    val files: List<LocalFile>,
) {
    /** Nothing was read: the app may not see this place yet. */
    val locked: Boolean get() = (place as? DevicePlace)?.locked == true

    /** The way to it, by name. */
    val path: List<String> get() = listOf(place.name) + at.trail
}

internal fun DevicePlace.at(trail: List<String>): File = trail.fold(folder) { folder, name -> File(folder, name) }

internal suspend fun loadFolder(at: OpenFolder, place: LibraryPlace, sort: Pair<FileSort, Boolean>, remote: RemoteFiles): LoadedFolder {
    val listing = try {
        when (place) {
            is DevicePlace -> if (place.locked) null else LocalFiles.list(place.at(at.trail))
            is ServerPlace -> remote.webdav(place.server, place.path + at.trail)
        }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
    // A name is what a folder's items are known by.
    val files = withContext(Dispatchers.Default) { listing?.visible(sort.first, sort.second).orEmpty().distinctBy { it.name } }
    return LoadedFolder(at, place, sort, listing, files)
}

/** Holds the focus, unseen, while one folder's list makes way for another's. The remote never lands on it. */
@Stable
internal class FocusPark {
    var on by mutableStateOf(false)
        private set
    var focused = false
    val requester = FocusRequester()

    /** Whether the focus is still where [park] left it, so that it may be moved on. */
    val waiting: Boolean get() = focused || !on

    fun park() {
        on = true
        if (!runCatching { requester.requestFocus() }.getOrDefault(false)) on = false
    }

    fun release() {
        on = false
    }
}

@Composable
internal fun FocusParkSpot(park: FocusPark) {
    Box(
        Modifier.size(1.dp).focusRequester(park.requester).onFocusChanged { park.focused = it.isFocused }
            .focusProperties { canFocus = park.on }.focusable(),
    )
}
