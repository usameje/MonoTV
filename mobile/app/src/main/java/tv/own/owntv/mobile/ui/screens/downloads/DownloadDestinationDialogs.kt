package tv.own.owntv.mobile.ui.screens.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.core.download.DownloadDestination
import tv.own.owntv.core.download.DownloadDestination.Step
import tv.own.owntv.core.download.DownloadServerProfile
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileBottomSheet
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.components.SheetScroll
import tv.own.owntv.mobile.ui.screens.settings.SheetText
import tv.own.owntv.mobile.ui.screens.settings.StageConfirmSheet
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageButton
import tv.own.owntv.mobile.ui.stage.StageButtonStyle
import tv.own.owntv.mobile.ui.stage.StageField
import tv.own.owntv.mobile.ui.stage.StageGroupLabel
import tv.own.owntv.mobile.ui.stage.StageMenuItem
import tv.own.owntv.mobile.ui.stage.StageSettingRow
import tv.own.owntv.mobile.ui.stage.StageSheetHeader
import tv.own.owntv.mobile.ui.stage.StageSwitch
import tv.own.owntv.mobile.ui.stage.stageAccent
import tv.own.owntv.mobile.ui.stage.stageText

/**
 * The "Download to" sheet, drawn from core's [DownloadDestination] exactly as the TV draws its popup:
 * one sheet whose content follows the step. The back gesture goes one step back. Hosted once by the
 * navigation host; Downloads opens the server list through [DownloadDestination.manage].
 */
@Composable
internal fun DownloadDestinationDialogs(destination: DownloadDestination = koinInject()) {
    val step by destination.step.collectAsStateWithLifecycle()
    val fallback by destination.fallback.collectAsStateWithLifecycle()
    when (val current = step) {
        null -> if (fallback.isNotEmpty()) StageConfirmSheet(
            title = stringResource(R.string.download_server_offline_prompt),
            text = fallback.joinToString("\n") { it.title },
            confirm = stringResource(R.string.download_server_continue_locally),
            cancel = stringResource(R.string.download_server_stop),
            onConfirm = { destination.answerFallback(local = true) },
            onDismiss = { destination.answerFallback(local = false) },
        )
        // One sheet for every other step, so moving between them changes its content in place.
        else -> MobileBottomSheet(onDismissRequest = destination::back) {
            when (current) {
                Step.Choose -> ChooseStep(destination)
                Step.Manage -> ManageStep(destination)
                is Step.Edit -> EditStep(destination, current)
                is Step.Browse -> BrowseStep(destination, current)
            }
        }
    }
}

@Composable
private fun ChooseStep(destination: DownloadDestination) {
    val all by destination.servers.collectAsStateWithLifecycle()
    val last by destination.selectedServer.collectAsStateWithLifecycle(initialValue = null)
    val busy by destination.busy.collectAsStateWithLifecycle()
    // Only servers that may be written to: a read-only one is for browsing and playing, and is
    // switched over in Download servers rather than offered here as a folder that would refuse.
    val servers = all.filterNot { it.readOnly }
    StageSheetHeader(stringResource(R.string.settings_download_folder))
    SheetScroll {
        StageMenuItem(stringResource(R.string.download_to_device), { if (!busy) destination.chooseDevice() },
            icon = MobileIcons.Download, value = stringResource(R.string.download_to_device_summary),
            selected = servers.none { it.id == last })
        StageGroupLabel(stringResource(R.string.download_servers).uppercase())
        if (servers.isEmpty()) SheetText(stringResource(R.string.download_server_none))
        servers.forEach { server ->
            ServerItem(server, selected = server.id == last) { if (!busy) destination.chooseServer(server) }
        }
        StageMenuItem(stringResource(R.string.download_server_add), destination::addServer, icon = MobileIcons.Add)
        SheetText(stringResource(R.string.recording_staging))
    }
    Message(destination)
}

@Composable
private fun ManageStep(destination: DownloadDestination) {
    val servers by destination.servers.collectAsStateWithLifecycle()
    StageSheetHeader(stringResource(R.string.download_servers))
    SheetScroll {
        if (servers.isEmpty()) SheetText(stringResource(R.string.download_server_none))
        val readOnly = stringResource(R.string.server_read_only)
        val writable = stringResource(R.string.settings_sources_webdav_use)
        servers.forEach { server ->
            ServerItem(server, selected = false, chevron = true, use = if (server.readOnly) readOnly else writable) { destination.edit(server) }
        }
        StageMenuItem(stringResource(R.string.download_server_add), destination::addServer, icon = MobileIcons.Add)
    }
}

@Composable
private fun EditStep(destination: DownloadDestination, step: Step.Edit) {
    val original = step.original
    // A server added from Downloads is there to receive downloads; one added elsewhere starts read-only.
    var readOnly by remember(original) { mutableStateOf(original?.readOnly ?: (step.from == null)) }
    var name by remember(original) { mutableStateOf(original?.name.orEmpty()) }
    var root by remember(original) { mutableStateOf(original?.root.orEmpty()) }
    var user by remember(original) { mutableStateOf(original?.username.orEmpty()) }
    var password by remember(original) { mutableStateOf("") }
    var confirmRemove by remember(original) { mutableStateOf(false) }
    val busy by destination.busy.collectAsStateWithLifecycle()
    val standalone = step.from == null
    StageSheetHeader(original?.title ?: stringResource(R.string.download_server_add),
        eyebrow = stringResource(if (standalone) R.string.settings_sources_home else R.string.download_servers))
    SheetScroll {
        // The same fields, in the same order, as a server in Add source.
        StageField(name, { name = it }, stringResource(R.string.download_server_name))
        StageField(root, { root = it }, stringResource(R.string.setup_server_url), placeholder = "https://server/dav", keyboardType = KeyboardType.Uri)
        SheetText(stringResource(R.string.server_protocol_examples))
        StageField(user, { user = it }, stringResource(R.string.setup_username))
        // A saved password is never read back into the form: empty keeps it, and the dots say one is there.
        StageField(password, { password = it }, stringResource(if (original != null) R.string.setup_password_keep else R.string.setup_password),
            password = true, placeholder = if (original != null) SAVED_PASSWORD else "")
        StageSettingRow(
            title = stringResource(R.string.server_read_only),
            subtitle = stringResource(R.string.server_read_only_help),
            role = Role.Switch,
            onClick = { readOnly = !readOnly },
        ) { StageSwitch(readOnly) }
        if (destination.plainHttpCredentials(root, user)) {
            Text(stringResource(R.string.download_server_plain_http), style = stageText(12f, 600),
                color = LocalStagePalette.current.warn, modifier = Modifier.padding(horizontal = 8.dp))
        }
    }
    Message(destination)
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (original != null) StageButton(onClick = { confirmRemove = true }, icon = MobileIcons.Delete, style = StageButtonStyle.DANGER)
        StageButton(onClick = { destination.test(name, root, user, password, readOnly) }, text = stringResource(R.string.setup_test_connection),
            enabled = !busy, modifier = Modifier.weight(1f))
        StageButton(onClick = { destination.save(name, root, user, password, readOnly) }, text = stringResource(R.string.common_save),
            style = StageButtonStyle.PRIMARY, enabled = !busy, modifier = Modifier.weight(1f))
    }
    if (confirmRemove && original != null) StageConfirmSheet(
        title = original.title,
        text = stringResource(R.string.download_server_remove_confirm, original.title),
        confirm = stringResource(R.string.settings_customize_remove),
        danger = true,
        onConfirm = { destination.remove(original) },
        onDismiss = { confirmRemove = false },
    )
}

/** A server's folders: where it is, "Use this folder", the folders, then New folder. */
@Composable
private fun BrowseStep(destination: DownloadDestination, step: Step.Browse) {
    var naming by remember(step) { mutableStateOf(false) }
    var folderName by remember(step) { mutableStateOf("") }
    val busy by destination.busy.collectAsStateWithLifecycle()
    StageSheetHeader(step.server.title, eyebrow = stringResource(R.string.settings_download_folder),
        subtitle = (listOf(stringResource(R.string.download_server_top_folder)) + step.path).joinToString(" / "))
    StageButton(onClick = { if (!busy) destination.useFolder() }, text = stringResource(R.string.setup_use_folder), icon = MobileIcons.Check,
        style = StageButtonStyle.PRIMARY, modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp))
    SheetScroll {
        if (step.path.isNotEmpty()) StageMenuItem(stringResource(R.string.setup_from_current_folder), destination::back, icon = MobileIcons.ArrowBack)
        step.folders.forEach { folder ->
            StageMenuItem(folder, { if (!busy) destination.open(folder) }, icon = MobileIcons.Folder, chevron = true)
        }
        if (naming) {
            StageField(folderName, { folderName = it }, stringResource(R.string.setup_folder_name),
                placeholder = stringResource(R.string.setup_folder_example),
                onImeDone = { destination.createFolder(folderName); naming = false })
        }
    }
    Message(destination)
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StageButton(onClick = destination::back, text = stringResource(R.string.common_back), modifier = Modifier.weight(1f))
        StageButton(
            onClick = { if (naming) { destination.createFolder(folderName); naming = false } else naming = true },
            text = stringResource(if (naming) R.string.common_create else R.string.setup_new_folder),
            icon = MobileIcons.Add, modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ServerItem(server: DownloadServerProfile, selected: Boolean, chevron: Boolean = false, use: String? = null, click: () -> Unit) {
    val host = server.root.substringAfter("://")
    val kind = stringResource(if (server.smb) R.string.setup_smb else R.string.setup_webdav)
    StageMenuItem(
        server.title, click, icon = MobileIcons.Storage, selected = selected, chevron = chevron,
        value = listOfNotNull(kind, host.takeIf { it != server.title }, use).joinToString(" · "),
    )
}

/** The sheet's last answer: an error in the danger colour, a success in accent. */
@Composable
private fun Message(destination: DownloadDestination) {
    val message by destination.message.collectAsStateWithLifecycle()
    message?.let {
        Text(stringResource(it.text), style = stageText(12.5f, 600), maxLines = 3, overflow = TextOverflow.Ellipsis,
            color = if (it.error) LocalStagePalette.current.danger else stageAccent.accent,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

/** Stands for a saved password the form does not show. */
private const val SAVED_PASSWORD = "••••••••"
