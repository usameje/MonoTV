package tv.own.owntv.features.library

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.download.DownloadServerProfile
import tv.own.owntv.core.download.DownloadServerProfileStore
import tv.own.owntv.core.storage.StorageAccess
import tv.own.owntv.core.files.FilePlaceKind
import tv.own.owntv.core.files.FilePlaces
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** A place Files starts from: a drive or folder of this device, or a folder on a server. */
internal sealed interface LibraryPlace {
    val key: String
    val name: String
}

internal data class DevicePlace(val folder: File, override val name: String, val drive: Boolean = false) : LibraryPlace {
    override val key = "device:${folder.path}"
}

internal data class ServerPlace(val server: DownloadServerProfile, val path: List<String>, override val name: String) : LibraryPlace {
    override val key = "server:${server.id}:${path.joinToString("/")}"
}

/** Files' places; [access] is false while the app may only read its own folder. */
internal data class LibraryPlaces(val all: List<LibraryPlace>, val access: Boolean)

/** An open folder: the [place] it is in and the names of the folders below it. */
internal data class OpenFolder(val place: String, val trail: List<String> = emptyList())

/** Where the folder at [path] is among [places]: in the closest one above it, or null when it is in none. */
internal fun folderAt(path: String?, places: List<LibraryPlace>): OpenFolder? {
    val folder = path?.let { File(it).normalize() } ?: return null
    val place = places.filterIsInstance<DevicePlace>()
        .filter { folder.startsWith(it.folder.normalize()) }
        .maxByOrNull { it.folder.path.length } ?: return null
    val below = folder.relativeTo(place.folder.normalize()).path
    return OpenFolder(place.key, below.split(File.separatorChar).filter { it.isNotEmpty() })
}

/** The folders added on servers that are still there; without one, each server whole. */
internal fun serverPlaces(places: FilePlaces, servers: List<DownloadServerProfile>): List<ServerPlace> {
    val added = places.of(FilePlaceKind.WEBDAV).mapNotNull { place ->
        servers.firstOrNull { it.id == place.server }?.let { ServerPlace(it, place.segments, place.name) }
    }
    return added.ifEmpty { servers.map { ServerPlace(it, emptyList(), it.title) } }
}

/** This device's drives, the folders added on them, then the servers. Null until the drives are known; [refresh] looks again. */
@Composable
internal fun rememberLibraryPlaces(settings: SettingsRepository, refresh: Int): LibraryPlaces? {
    val context = LocalContext.current
    val added by settings.activeFilePlaces.collectAsStateWithLifecycle(null)
    val servers by koinInject<DownloadServerProfileStore>().profiles.collectAsStateWithLifecycle()
    val storage by produceState<Pair<Boolean, List<StorageAccess.StorageRoot>>?>(null, refresh) {
        value = withContext(Dispatchers.IO) {
            val access = StorageAccess.hasStorageAccess(context)
            access to StorageAccess.storageRoots(context).filter { access || it.kind == StorageAccess.RootKind.APP }
        }
    }
    val (access, roots) = storage ?: return null
    val folders = added ?: return null
    val drives = roots.map { DevicePlace(it.file, it.label(), drive = true) }
    return remember(drives, folders, servers, access) {
        val onDevice = folders.of(FilePlaceKind.DEVICE).filter { access && it.location.startsWith('/') }.map { DevicePlace(File(it.location), it.name) }
        LibraryPlaces((drives + onDevice + serverPlaces(folders, servers)).distinctBy { it.key }, access)
    }
}

@Composable
private fun StorageAccess.StorageRoot.label(): String = when (kind) {
    StorageAccess.RootKind.INTERNAL -> stringResource(R.string.download_to_device)
    StorageAccess.RootKind.REMOVABLE -> volumeName ?: stringResource(R.string.content_storage_removable)
    StorageAccess.RootKind.APP -> stringResource(R.string.content_storage_app)
}

private val LibraryPlace.icon: OwnTVIcon
    get() = when (this) {
        is DevicePlace -> if (drive) OwnTVIcon.LIVE_TV else OwnTVIcon.FOLDER
        is ServerPlace -> OwnTVIcon.NETWORK
    }

/**
 * The places at the page's start side, with adding one below them and, without it, access to the whole device. The
 * open place holds [chosen], where focus comes in; it only leaves towards the files ([forward]) or up to the pills.
 */
@Composable
internal fun PlaceList(
    places: LibraryPlaces?,
    open: String?,
    chosen: FocusRequester,
    forward: FocusDirection,
    onOpen: (LibraryPlace) -> Unit,
    onAdd: () -> Unit,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val all = places?.all.orEmpty()
    val target = all.firstOrNull { it.key == open } ?: all.firstOrNull()
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .focusProperties {
                onEnter = { runCatching { chosen.requestFocus() } }
                onExit = { if (requestedFocusDirection in ALL_MOVES - forward) cancelFocusChange() }
            }
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs),
    ) {
        all.forEachIndexed { index, place ->
            val top = if (index == 0) Modifier.onUpKey(onUp) else Modifier
            PlaceRow(place.name, place.icon, place.key == open, { onOpen(place) }, if (place == target) top.focusRequester(chosen) else top)
        }
        if (places?.access == false) {
            PlaceRow(stringResource(R.string.setup_grant_storage_access), OwnTVIcon.LOCK, false, { StorageAccess.openStoragePermissionSettings(context) })
        }
        val alone = if (target == null) Modifier.onUpKey(onUp).focusRequester(chosen) else Modifier
        PlaceRow(stringResource(R.string.library_add_place), OwnTVIcon.ADD, false, onAdd, alone)
    }
}

@Composable
private fun PlaceRow(label: String, icon: OwnTVIcon, open: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val color = if (focused) colors.onFocus else colors.onBackground
    val fill = when {
        focused -> colors.focusFill
        open -> colors.surface
        else -> colors.background.copy(alpha = 0f)
    }
    Row(
        modifier
            .fillMaxWidth()
            .clip(MonoThemeTokens.shapes.medium)
            .background(fill)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = spacing.md, vertical = spacing.md),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(icon, color, Modifier.size(20.dp))
        MonoText(label, style = MonoThemeTokens.typography.label, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
