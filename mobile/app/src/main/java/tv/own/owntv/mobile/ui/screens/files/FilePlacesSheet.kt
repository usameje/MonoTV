package tv.own.owntv.mobile.ui.screens.files

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import tv.own.owntv.core.download.DownloadDestination
import tv.own.owntv.core.files.FilePlace
import tv.own.owntv.core.files.FilePlaceKind
import tv.own.owntv.core.files.FilePlacePicker
import tv.own.owntv.core.files.FilePlacePicker.Step
import tv.own.owntv.core.files.FilePlaces
import tv.own.owntv.core.storage.StorageAccess
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileBottomSheet
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageButton
import tv.own.owntv.mobile.ui.stage.StageGroupLabel
import tv.own.owntv.mobile.ui.stage.StageMenuItem
import tv.own.owntv.mobile.ui.stage.StageSheetHeader
import tv.own.owntv.mobile.ui.stage.stageText

/** The name a tab and a kind of folder go by. */
@Composable
internal fun FilePlaceKind.label(): String = stringResource(
    when (this) {
        FilePlaceKind.DEVICE -> R.string.download_to_device
        FilePlaceKind.JELLYFIN -> R.string.setup_jellyfin
        FilePlaceKind.WEBDAV -> R.string.server_protocols
    },
)

internal fun FilePlaceKind.icon(): ImageVector = when (this) {
    FilePlaceKind.DEVICE -> MobileIcons.Phone
    FilePlaceKind.JELLYFIN -> MobileIcons.PlaylistPlay
    FilePlaceKind.WEBDAV -> MobileIcons.Storage
}

/**
 * Files' Manage sheet, drawn from core's [FilePlacePicker]: the added folders with Remove, then Add →
 * kind → server → folders, "Add this folder" as often as the user likes. A folder on this phone comes
 * from the system's folder picker, which grants the lasting access Files needs to read it. A new
 * Jellyfin server is added in Settings ([onAddJellyfin]); a new WebDAV server in the shared server sheet.
 */
@Composable
internal fun FilePlacesSheet(onAddJellyfin: () -> Unit, picker: FilePlacePicker = koinInject()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val step by picker.step.collectAsStateWithLifecycle()
    val places by picker.places.collectAsStateWithLifecycle(FilePlaces())
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) scope.launch {
            val granted = withContext(Dispatchers.IO) {
                StorageAccess.persistAccess(context, uri) || StorageAccess.persistAccess(context, uri, readOnly = true)
            }
            if (granted) picker.addDevice(uri.toString(), StorageAccess.folderLabel(uri.toString()).orEmpty().ifBlank { uri.lastPathSegment.orEmpty() })
        }
    }
    when (val current = step ?: return) {
        Step.Places -> MobileBottomSheet(onDismissRequest = picker::close, title = stringResource(R.string.files_manage)) {
            StageSheetHeader(stringResource(R.string.files_manage))
            if (places.places.isEmpty()) SheetNote(stringResource(R.string.files_places_none))
            FilePlaceKind.entries.forEach { kind ->
                val added = places.of(kind)
                if (added.isNotEmpty()) StageGroupLabel(kind.label(), Modifier.padding(start = 8.dp, top = 6.dp))
                added.forEach { place -> PlaceItem(place, picker) }
            }
            StageMenuItem(stringResource(R.string.files_add_folder), onClick = picker::add, icon = MobileIcons.Add)
        }
        Step.Kinds -> MobileBottomSheet(onDismissRequest = picker::back, title = stringResource(R.string.files_add_folder)) {
            StageSheetHeader(stringResource(R.string.files_add_folder), eyebrow = stringResource(R.string.files_manage))
            FilePlaceKind.entries.forEach { kind ->
                StageMenuItem(kind.label(), onClick = {
                    if (kind == FilePlaceKind.DEVICE) {
                        picker.back()
                        chooser.launch(null)
                    } else picker.choose(kind)
                }, icon = kind.icon(), chevron = true)
            }
        }
        is Step.Servers -> ServersSheet(current, picker, onAddJellyfin)
        is Step.Browse -> BrowseSheet(current, picker, places)
    }
}

@Composable
private fun SheetNote(text: String, danger: Boolean = false) {
    val palette = LocalStagePalette.current
    Text(text, Modifier.padding(start = 8.dp, end = 8.dp, bottom = 10.dp), style = stageText(13f, 500),
        color = if (danger) palette.danger else palette.muted)
}

@Composable
private fun PlaceItem(place: FilePlace, picker: FilePlacePicker) {
    val servers by picker.webdavServers.collectAsStateWithLifecycle()
    val jellyfin by picker.jellyfinSources.collectAsStateWithLifecycle(emptyList())
    val where = when (place.kind) {
        FilePlaceKind.DEVICE -> StorageAccess.folderLabel(place.location)
        FilePlaceKind.JELLYFIN -> jellyfin.firstOrNull { it.url == place.server && it.username == place.user }?.name ?: place.server
        FilePlaceKind.WEBDAV -> (listOfNotNull(servers.firstOrNull { it.id == place.server }?.title) + place.segments).joinToString(" / ")
    }
    StageMenuItem(
        listOfNotNull(place.name, where?.takeIf { it.isNotBlank() && it != place.name })
            .joinToString(stringResource(R.string.content_epg_bits_separator)),
        onClick = { picker.remove(place) },
        icon = place.kind.icon(),
        value = stringResource(R.string.settings_customize_remove),
    )
}

@Composable
private fun ServersSheet(step: Step.Servers, picker: FilePlacePicker, onAddJellyfin: () -> Unit) {
    val destination = koinInject<DownloadDestination>()
    MobileBottomSheet(onDismissRequest = picker::back, title = step.kind.label()) {
        StageSheetHeader(step.kind.label(), eyebrow = stringResource(R.string.files_add_folder))
        if (step.kind == FilePlaceKind.JELLYFIN) {
            val sources by picker.jellyfinSources.collectAsStateWithLifecycle(emptyList())
            sources.forEach { source ->
                StageMenuItem(source.name, onClick = { picker.chooseJellyfin(source) }, icon = MobileIcons.PlaylistPlay, chevron = true)
            }
            StageMenuItem(stringResource(R.string.files_add_jellyfin), onClick = { picker.close(); onAddJellyfin() }, icon = MobileIcons.Add)
        } else {
            val servers by picker.webdavServers.collectAsStateWithLifecycle()
            servers.forEach { server ->
                StageMenuItem(server.title, onClick = { picker.chooseWebdav(server) }, icon = MobileIcons.Storage, chevron = true)
            }
            StageMenuItem(stringResource(R.string.download_server_add), onClick = { picker.close(); destination.addServer() }, icon = MobileIcons.Add)
        }
    }
}

/** A server's folders: where it is, "Add this folder", then the folders. */
@Composable
private fun BrowseSheet(step: Step.Browse, picker: FilePlacePicker, places: FilePlaces) {
    val busy by picker.busy.collectAsStateWithLifecycle()
    val error by picker.error.collectAsStateWithLifecycle()
    val place = picker.placeOf(step)
    val added = place != null && places.places.any { it.sameAs(place) }
    MobileBottomSheet(onDismissRequest = picker::back, title = step.serverName) {
        StageSheetHeader(
            step.trail.lastOrNull()?.name ?: step.serverName,
            subtitle = (listOf(step.serverName) + step.trail.map { it.name }).joinToString(" / "),
            eyebrow = stringResource(R.string.files_add_folder),
        )
        val selected by picker.selected.collectAsStateWithLifecycle()
        fun inFiles(folder: FilePlacePicker.Folder) = picker.placeFor(step, folder)?.let { p -> places.places.any { it.sameAs(p) } } == true
        val open = step.folders.filterNot(::inFiles)
        val allTicked = open.isNotEmpty() && open.all { it.id in selected }
        if (place != null) {
            StageButton(
                onClick = { if (!added) picker.addThis() },
                text = stringResource(if (added) R.string.files_folder_added else R.string.files_add_this_folder),
                icon = if (added) MobileIcons.Check else MobileIcons.Add,
                style = if (added || selected.isNotEmpty()) tv.own.owntv.mobile.ui.stage.StageButtonStyle.SECONDARY else tv.own.owntv.mobile.ui.stage.StageButtonStyle.PRIMARY,
                modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
            )
        }
        if (open.isNotEmpty()) {
            androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StageButton(
                    onClick = { picker.toggleAll(places) },
                    text = stringResource(if (allTicked) R.string.files_select_none else R.string.files_select_all),
                    icon = MobileIcons.Check, style = tv.own.owntv.mobile.ui.stage.StageButtonStyle.SECONDARY,
                    modifier = Modifier.weight(1f),
                )
                if (selected.isNotEmpty()) StageButton(
                    onClick = picker::addSelected,
                    text = androidx.compose.ui.res.pluralStringResource(R.plurals.files_add_selected, selected.size, selected.size),
                    icon = MobileIcons.Add, style = tv.own.owntv.mobile.ui.stage.StageButtonStyle.PRIMARY,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (step.trail.isNotEmpty()) {
            StageMenuItem(stringResource(R.string.setup_from_current_folder), onClick = picker::back, icon = MobileIcons.ArrowBack)
        }
        // The tick box adds the folder to the selection; the rest of the row opens it.
        step.folders.forEach { folder ->
            val already = inFiles(folder)
            StageMenuItem(folder.name, onClick = { if (!busy) picker.open(folder) }, chevron = true,
                value = if (already) stringResource(R.string.files_folder_added) else null,
                leading = { TickBox(already || folder.id in selected, enabled = !already) { picker.toggle(folder) } })
        }
        error?.let { SheetNote(stringResource(it), danger = true) }
        if (!busy && error == null && step.folders.isEmpty()) SheetNote(stringResource(R.string.files_no_subfolders))
    }
}

/** A folder's tick box in the browse list: 22 dp, a dim ring, ticked = accent fill with a tick. 44 dp to tap. */
@Composable
private fun TickBox(on: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val accent = tv.own.owntv.mobile.ui.stage.stageAccent
    val dim = LocalStagePalette.current.dim
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp)
    androidx.compose.foundation.layout.Box(
        Modifier.size(44.dp).toggleable(on, enabled = enabled, role = androidx.compose.ui.semantics.Role.Checkbox) { onToggle() },
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier.size(22.dp).then(
                if (on) Modifier.background(accent.accent.copy(alpha = if (enabled) 1f else 0.5f), shape)
                else Modifier.border(2.dp, dim, shape),
            ),
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) {
            if (on) androidx.compose.material3.Icon(MobileIcons.Check, null, tint = accent.onAccent, modifier = Modifier.size(16.dp))
        }
    }
}

/** Files' tabs — only when a second kind exists — then Manage folders. */
@Composable
internal fun FilesTabs(tabs: List<FilePlaceKind>, selected: FilePlaceKind, onSelect: (FilePlaceKind) -> Unit, onManage: () -> Unit) {
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        if (tabs.size > 1) {
            tv.own.owntv.mobile.ui.stage.StageSegmented(
                options = tabs.map { it.label() },
                selected = tabs.indexOf(selected),
                onSelect = { onSelect(tabs[it]) },
                modifier = Modifier.weight(1f),
                fill = true,
            )
        } else {
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        }
        tv.own.owntv.mobile.ui.stage.StageTool(onClick = onManage, icon = MobileIcons.Settings,
            contentDescription = stringResource(R.string.files_manage), label = if (tabs.size > 1) null else stringResource(R.string.files_manage))
    }
}
