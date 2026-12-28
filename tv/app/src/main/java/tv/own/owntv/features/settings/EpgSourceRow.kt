package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import androidx.compose.ui.focus.onFocusChanged
import tv.own.owntv.core.epg.EpgSource
import tv.own.owntv.core.settings.EpgAutoRefresh
import tv.own.owntv.core.settings.EpgRefresh
import tv.own.owntv.features.settings.page.SettingsInnerRow
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.core.sync.work.EpgSyncState
import tv.own.owntv.core.util.classifySyncFailure
import tv.own.owntv.ui.components.displayText

/** One guide on the EPG Sources list: its status line, its badge and its actions. */
@Composable
internal fun EpgRow(
    source: EpgSource,
    autoRefresh: EpgRefresh,
    counts: suspend () -> Triple<Int, Int, Int>,
    syncState: EpgSyncState,
    deleting: Boolean,
    rowFocus: FocusRequester?,
    priority: String?,
    orderActions: List<StageAction>,
    onFocused: () -> Unit,
    onResync: () -> Unit,
    onCancelSync: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val count by produceState<Triple<Int, Int, Int>?>(initialValue = null, source.id, source.lastSyncAt, source.lastError) {
        value = runCatching { counts() }.getOrNull()
    }
    val activeSync = syncState as? EpgSyncState.Syncing
    val syncPercent = activeSync?.let {
        if (it.baseProgrammes > 0 && it.programmes > 0) {
            ((it.programmes.toLong() * 100) / it.baseProgrammes).toInt().coerceAtMost(99)
        } else {
            null
        }
    }
    val subtitle = if (tv.own.owntv.core.repository.EpgRepository.stalkerSourceIdOf(source.url) != null) {
        stringResource(R.string.settings_epg_sources_portal_guide)
    } else {
        // Never the account's user name and password: an XMLTV address often carries both.
        tv.own.owntv.core.network.HttpClient.redactUrl(source.url)
    }
    val status = epgSourceStatus(source, count, activeSync)
    val badge = when {
        deleting -> stringResource(R.string.settings_epg_sources_deleting)
        activeSync != null -> syncPercent?.let { stringResource(R.string.settings_epg_sources_syncing_percent, it) }
            ?: stringResource(R.string.settings_epg_sources_syncing_label)
        autoRefresh.mode != EpgAutoRefresh.OFF -> stringResource(R.string.settings_sources_auto_refresh, epgRefreshLabel(autoRefresh))
        else -> null
    }
    val actions = epgSourceActions(deleting, syncState, orderActions, onResync, onCancelSync, onEdit, onDelete)
    SettingsInnerRow(
        icon = OwnTVIcon.EPG,
        title = source.name,
        line = status,
        value = badge?.let { SettingValue.Action(it) },
        onClick = {},
        modifier = Modifier
            .then(if (rowFocus != null) Modifier.focusRequester(rowFocus) else Modifier)
            .onFocusChanged { if (it.isFocused) onFocused() },
        // The address on one line, how it stands under it.
        help = SettingHelp(source.name, listOfNotNull(subtitle, status, priority).joinToString("\n")),
        actions = actions,
    )
}

/** The line under a guide's name: live sync progress, the last error, or what the guide holds. */
@Composable
private fun epgSourceStatus(
    source: EpgSource,
    count: Triple<Int, Int, Int>?,
    activeSync: EpgSyncState.Syncing?,
): String {
    val catchupNote = count?.third?.takeIf { it > 0 }?.let {
        pluralStringResource(R.plurals.settings_epg_sources_catchup, it, it)
    }
    return when {
        activeSync != null -> when {
            activeSync.programmes > 0 -> stringResource(
                R.string.settings_epg_sources_status_count,
                pluralStringResource(R.plurals.settings_epg_sources_status_count_channels, activeSync.channels, activeSync.channels),
                pluralStringResource(R.plurals.settings_epg_sources_status_count_programmes, activeSync.programmes, activeSync.programmes),
            )
            activeSync.channels > 0 -> pluralStringResource(
                R.plurals.settings_epg_sources_status_count_channels,
                activeSync.channels,
                activeSync.channels,
            )
            else -> stringResource(R.string.settings_epg_sources_connecting)
        }
        source.lastError != null -> stringResource(
            R.string.settings_epg_sources_error,
            classifySyncFailure(source.lastError, online = true).displayText(),
        )
        count != null && count.second > 0 -> {
            val counts = stringResource(
                R.string.settings_epg_sources_status_count,
                pluralStringResource(R.plurals.settings_epg_sources_status_count_channels, count.first, count.first),
                pluralStringResource(R.plurals.settings_epg_sources_status_count_programmes, count.second, count.second),
            )
            if (catchupNote != null) stringResource(R.string.settings_epg_sources_status_count_with_catchup, counts, catchupNote)
            else counts
        }
        source.lastSyncAt != null -> catchupNote?.let {
            stringResource(R.string.settings_epg_sources_status_synced_with_catchup, it)
        } ?: stringResource(R.string.settings_epg_sources_status_synced)
        else -> stringResource(R.string.settings_epg_sources_not_synced)
    }
}

/** Re-sync (Cancel while syncing), Edit, the [orderActions] and Delete for one guide's panel. */
@Composable
private fun epgSourceActions(
    deleting: Boolean,
    syncState: EpgSyncState,
    orderActions: List<StageAction>,
    onResync: () -> Unit,
    onCancelSync: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
): List<StageAction> {
    // While the guide data is being deleted the actions go: the row is on its way out.
    if (deleting) return emptyList()
    return listOf(
        StageAction(
            OwnTVIcon.REFRESH,
            stringResource(if (syncState.isActive) R.string.common_cancel else R.string.settings_sources_resync),
            if (syncState.isActive) onCancelSync else onResync,
        ),
        StageAction(OwnTVIcon.PENCIL, stringResource(R.string.common_edit), onEdit),
    ) + orderActions + StageAction(OwnTVIcon.TRASH, stringResource(R.string.common_delete), onDelete, danger = true)
}
