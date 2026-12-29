package tv.own.owntv.features.shell.components

import tv.own.owntv.features.shell.host.LocalShowChannelNumbers
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.features.settings.page.SettingsChoice
import tv.own.owntv.features.settings.page.SettingsLongList
import tv.own.owntv.features.settings.page.SettingsListSearch

// Settings › App › App startup: the startup choice and the channel picker for "Specific channel".

@Composable
private fun StartupChannelPickerDialog(
    query: String,
    channels: List<tv.own.owntv.core.database.entity.ChannelEntity>,
    selected: tv.own.owntv.core.settings.StartupChannelRef?,
    onQueryChange: (String) -> Unit,
    onSelect: (tv.own.owntv.core.database.entity.ChannelEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val numbers = LocalShowChannelNumbers.current
    val chosen = channels.firstOrNull { channel ->
        selected != null && selected.sourceId == channel.sourceId &&
            if (!selected.remoteId.isNullOrBlank() && !channel.remoteId.isNullOrBlank()) selected.remoteId == channel.remoteId else selected.name == channel.name
    }
    val nothing = if (query.isBlank()) stringResource(R.string.content_no_channels_here) else stringResource(R.string.content_no_channels_found, query)
    SettingsLongList(
        icon = OwnTVIcon.LIVE_TV,
        title = stringResource(R.string.settings_startup_specific_channel),
        help = stringResource(R.string.settings_app_startup_description),
        choices = channels.map { SettingsChoice(it.id, it.name, it.number?.toString()?.takeIf { numbers }) },
        chosen = chosen?.id ?: NO_CHANNEL,
        onChoose = { id -> channels.firstOrNull { it.id == id }?.let(onSelect) },
        onClose = onDismiss,
        search = SettingsListSearch(query, nothing, onQueryChange),
    )
}

/** No channel is chosen yet. */
private const val NO_CHANNEL = -1L

@Composable
internal fun startupLabel(mode: tv.own.owntv.core.settings.StartupMode): String = stringResource(
    when (mode) {
        tv.own.owntv.core.settings.StartupMode.HOME -> R.string.settings_startup_home
        tv.own.owntv.core.settings.StartupMode.LAST_CHANNEL -> R.string.settings_startup_last_channel
        tv.own.owntv.core.settings.StartupMode.LAST_CHANNEL_GUIDE -> R.string.settings_startup_last_channel_guide
        tv.own.owntv.core.settings.StartupMode.LAST_CHANNEL_LIVE -> R.string.settings_startup_last_channel_live
        tv.own.owntv.core.settings.StartupMode.FAVORITES -> R.string.settings_startup_favorites
        tv.own.owntv.core.settings.StartupMode.SPECIFIC_CHANNEL -> R.string.settings_startup_specific_channel
    },
)

@Composable
internal fun StartupChannelPickerHost(settingsVm: SettingsViewModel, startupChannel: tv.own.owntv.core.settings.StartupChannelRef?, onClose: () -> Unit) {
    val startupChannelQuery by settingsVm.startupChannelQuery.collectAsStateWithLifecycle()
    val startupChannelResults by settingsVm.startupChannelResults.collectAsStateWithLifecycle()
    StartupChannelPickerDialog(
        query = startupChannelQuery,
        channels = startupChannelResults,
        selected = startupChannel,
        onQueryChange = settingsVm::setStartupChannelQuery,
        onSelect = {
            settingsVm.setStartupChannel(it)
            onClose()
        },
        onDismiss = { onClose() },
    )
}
