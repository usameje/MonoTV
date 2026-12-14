package tv.own.owntv.mobile.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.core.download.DownloadDestination
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageButton
import tv.own.owntv.mobile.ui.stage.StageButtonStyle
import tv.own.owntv.mobile.ui.stage.StageSettingRow
import tv.own.owntv.mobile.ui.stage.StageSwitch
import tv.own.owntv.mobile.ui.stage.StageTextRow
import tv.own.owntv.mobile.ui.stage.stageAccent

/**
 * A WebDAV or SMB server in Add source: the same profile Downloads › Download servers keeps, tested
 * and saved without becoming the download folder. Read only starts on, so a library is never written to
 * unless the switch is turned off.
 */
@Composable
internal fun ServerSourceFields(
    smb: Boolean,
    name: String,
    onName: (String) -> Unit,
    onSaved: () -> Unit,
    /** Filled from a submission sent from another device. */
    initialAddress: String = "",
    initialUser: String = "",
    initialPassword: String = "",
    initialReadOnly: Boolean = true,
) {
    val destination = koinInject<DownloadDestination>()
    val scope = rememberCoroutineScope()
    val palette = LocalStagePalette.current
    var address by remember(smb, initialAddress) { mutableStateOf(initialAddress) }
    var user by remember(initialUser) { mutableStateOf(initialUser) }
    var password by remember(initialPassword) { mutableStateOf(initialPassword) }
    var readOnly by remember(initialReadOnly) { mutableStateOf(initialReadOnly) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<DownloadDestination.Message?>(null) }
    fun submit(save: Boolean) {
        if (busy || address.isBlank()) return
        busy = true
        message = null
        scope.launch {
            val answer = destination.submit(name, address, user, password, readOnly, save)
            busy = false
            if (answer == null) onSaved() else message = answer
        }
    }
    Column {
        StageTextRow(MobileIcons.Edit, stringResource(R.string.setup_source_name_optional), name, onName)
        StageTextRow(
            MobileIcons.Storage, stringResource(R.string.setup_server_url), address, { address = it },
            placeholder = if (smb) SMB_EXAMPLE else WEBDAV_EXAMPLE, keyboardType = KeyboardType.Uri,
        )
        if (smb) Text(stringResource(R.string.setup_smb_help), color = palette.muted, modifier = Modifier.padding(start = TEXT_INSET, end = 12.dp))
        StageTextRow(MobileIcons.Person, stringResource(R.string.setup_username), user, { user = it })
        StageTextRow(MobileIcons.Lock, stringResource(R.string.setup_password), password, { password = it }, password = true)
        StageSettingRow(
            icon = MobileIcons.Lock,
            title = stringResource(R.string.server_read_only),
            subtitle = stringResource(R.string.server_read_only_help),
            role = Role.Switch,
            onClick = { readOnly = !readOnly },
        ) { StageSwitch(readOnly) }
        if (destination.plainHttpCredentials(address, user)) {
            Text(stringResource(R.string.download_server_plain_http), color = palette.warn, modifier = Modifier.padding(start = TEXT_INSET, end = 12.dp))
        }
        if (busy) Text(stringResource(R.string.settings_connecting), color = palette.muted, modifier = Modifier.padding(start = TEXT_INSET, end = 12.dp))
        message?.let {
            Text(stringResource(it.text), color = if (it.error) palette.danger else stageAccent.accent, modifier = Modifier.padding(start = TEXT_INSET, end = 12.dp))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StageButton(text = stringResource(R.string.setup_test_connection), enabled = address.isNotBlank() && !busy,
                onClick = { submit(save = false) }, modifier = Modifier.weight(1f))
            StageButton(
                text = stringResource(R.string.common_save), enabled = address.isNotBlank() && !busy, onClick = { submit(save = true) },
                style = StageButtonStyle.PRIMARY, modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Address placeholders: examples of a format, the same in every language. */
private const val WEBDAV_EXAMPLE = "https://server/dav"
private const val SMB_EXAMPLE = "smb://192.168.1.10/share"

/** Where a row's title starts, for the lines between rows. */
private val TEXT_INSET = 58.dp
