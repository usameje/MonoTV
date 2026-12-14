package tv.own.owntv.mobile.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.koin.compose.koinInject
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.jellyfin.JellyfinClient
import tv.own.owntv.core.jellyfin.JellyfinSignIn
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageButton
import tv.own.owntv.mobile.ui.stage.StageButtonStyle
import tv.own.owntv.mobile.ui.stage.StageGroupLabel
import tv.own.owntv.mobile.ui.stage.StageSettingRow
import tv.own.owntv.mobile.ui.stage.StageTextRow
import tv.own.owntv.mobile.ui.stage.stageText

@Composable
internal fun JellyfinSourceFields(
    name: String,
    onName: (String) -> Unit,
    address: String,
    onAddress: (String) -> Unit,
    existing: SourceEntity? = null,
    onAdd: (String, JellyfinClient.Connection) -> Unit,
    onRename: ((String) -> Unit)? = null,
    /** A username and password sent from Companion, filled in for the user to sign in with. */
    initialUser: String = "",
    initialPassword: String = "",
) {
    val client = koinInject<JellyfinClient>()
    val scope = rememberCoroutineScope()
    val signIn = remember(client, scope) { JellyfinSignIn(client, scope) }
    val palette = LocalStagePalette.current
    var username by remember(initialUser) { mutableStateOf(initialUser) }
    var password by remember(initialPassword) { mutableStateOf(initialPassword) }
    val connection = signIn.connection
    Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (connection != null) {
            StageGroupLabel(stringResource(R.string.jellyfin_libraries))
            if (connection.libraries.isEmpty()) {
                Text(stringResource(R.string.jellyfin_no_libraries), color = palette.muted, modifier = Modifier.padding(horizontal = 12.dp))
            }
            connection.libraries.forEach { StageSettingRow(title = it.name, icon = MobileIcons.Folder) }
            val action = if (existing == null) R.string.setup_start_import else R.string.setup_update_source_save
            StageButton(
                text = stringResource(action), onClick = { onAdd(name, connection) },
                style = StageButtonStyle.PRIMARY, modifier = Modifier.padding(top = 8.dp),
            )
            return@Column
        }
        if (signIn.pending) {
            val code = signIn.code
            if (code != null) {
                Text(code, color = palette.text, style = stageText(32f, 800))
                Text(stringResource(R.string.jellyfin_quick_connect_help), color = palette.text)
            } else {
                Text(stringResource(R.string.settings_connecting), color = palette.text)
            }
            StageButton(text = stringResource(R.string.common_cancel), onClick = signIn::cancel)
            return@Column
        }
        StageTextRow(MobileIcons.Edit, stringResource(R.string.setup_source_name_optional), name, onName)
        if (existing != null && onRename != null) {
            StageButton(text = stringResource(R.string.setup_update_source_save), onClick = { onRename(name) })
        }
        if (existing?.password != null) return@Column
        if (existing == null) {
            StageTextRow(MobileIcons.Edit, stringResource(R.string.setup_server_url), address, onAddress, keyboardType = KeyboardType.Uri)
        }
        StageTextRow(MobileIcons.Person, stringResource(R.string.setup_username), username, { username = it })
        StageTextRow(MobileIcons.Edit, stringResource(R.string.setup_password), password, { password = it }, password = true)
        StageButton(
            text = stringResource(R.string.jellyfin_sign_in), enabled = address.isNotBlank() && username.isNotBlank(),
            onClick = {
                signIn.start(address, username, password, quickConnect = false, existingUser = existing?.username)
                password = ""
            },
        )
        StageButton(text = stringResource(R.string.jellyfin_quick_connect), enabled = address.isNotBlank(), onClick = {
            signIn.start(address, "", "", quickConnect = true, existingUser = existing?.username)
        })
        signIn.failure?.let { Text(stringResource(it), color = palette.danger) }
    }
}
