package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import androidx.compose.ui.focus.onFocusChanged
import tv.own.owntv.core.epg.EpgSource
import tv.own.owntv.core.settings.EpgAutoRefresh
import tv.own.owntv.core.settings.EpgRefresh
import tv.own.owntv.features.settings.page.BadgeTone
import tv.own.owntv.features.settings.page.SettingsBadge
import tv.own.owntv.features.settings.page.SettingsInnerRow
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.core.sync.work.EpgSyncState
import tv.own.owntv.core.util.classifySyncFailure
import tv.own.owntv.ui.components.displayText
import tv.own.owntv.ui.format.formatBestDate
import tv.own.owntv.ui.format.formatBestDateTime
import tv.own.owntv.ui.format.formatSystemTime
import tv.own.owntv.ui.shared.format.westernDigits
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

private const val EPG_DATE_SKELETON = "MMMd"

internal data class EpgFactLabels(
    val channels: String,
    val programmes: String,
    val catchup: String,
    val lastSync: String,
    val autoRefresh: String,
    val priority: String,
)

/** Last-sync badge at a guide row's end, or null while syncing or deleting. */
internal fun epgSyncBadge(
    lastSyncAt: Long?,
    lastError: String?,
    syncing: Boolean,
    deleting: Boolean,
    failedLabel: String,
    notSyncedLabel: String,
    formatTime: (Long) -> String,
    formatDayMonth: (Long) -> String,
    nowMs: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault(),
): SettingsBadge? = when {
    syncing || deleting -> null
    lastError != null -> SettingsBadge(failedLabel, BadgeTone.BAD)
    lastSyncAt != null -> {
        val text = if (isSameCalendarDay(lastSyncAt, nowMs, timeZone)) formatTime(lastSyncAt) else formatDayMonth(lastSyncAt)
        SettingsBadge(text.westernDigits(), BadgeTone.GOOD)
    }
    else -> SettingsBadge(notSyncedLabel, BadgeTone.NEUTRAL)
}

internal fun isSameCalendarDay(aMs: Long, bMs: Long, timeZone: TimeZone = TimeZone.getDefault()): Boolean {
    val a = Calendar.getInstance(timeZone).apply { timeInMillis = aMs }
    val b = Calendar.getInstance(timeZone).apply { timeInMillis = bMs }
    return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
}

/** Builds the end-panel facts for one guide; omits unknown values and never includes an address. */
internal fun buildEpgFacts(
    channels: Int,
    programmes: Int,
    catchup: Int,
    lastSyncText: String?,
    autoRefreshLabel: String?,
    priority: String?,
    labels: EpgFactLabels,
    locale: Locale = Locale.getDefault(),
): List<SettingFact> = buildList {
    if (channels > 0) add(SettingFact(OwnTVIcon.LIVE_TV, labels.channels, formatFactNumber(channels, locale)))
    if (programmes > 0) add(SettingFact(OwnTVIcon.EPG, labels.programmes, formatFactNumber(programmes, locale)))
    if (catchup > 0) add(SettingFact(OwnTVIcon.CATCHUP, labels.catchup, formatFactNumber(catchup, locale)))
    if (!lastSyncText.isNullOrBlank()) add(SettingFact(OwnTVIcon.CLOCK, labels.lastSync, lastSyncText))
    if (!autoRefreshLabel.isNullOrBlank()) add(SettingFact(OwnTVIcon.REFRESH, labels.autoRefresh, autoRefreshLabel))
    if (!priority.isNullOrBlank()) add(SettingFact(OwnTVIcon.SORT, labels.priority, priority))
}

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
    priorityHelp: String?,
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
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val activeSync = syncState as? EpgSyncState.Syncing
    val errorText = source.lastError?.let { classifySyncFailure(it, online = true).displayText() }
    val portalGuide = tv.own.owntv.core.repository.EpgRepository.stalkerSourceIdOf(source.url) != null
    val facts = buildEpgFacts(
        channels = activeSync?.channels?.takeIf { it > 0 } ?: count?.first ?: 0,
        programmes = activeSync?.programmes?.takeIf { it > 0 } ?: count?.second ?: 0,
        catchup = count?.third ?: 0,
        lastSyncText = source.lastSyncAt?.let { formatBestDateTime(context, EPG_DATE_SKELETON, it) },
        autoRefreshLabel = if (autoRefresh.mode != EpgAutoRefresh.OFF) epgRefreshLabel(autoRefresh) else null,
        priority = priority,
        labels = epgFactLabels(),
        locale = locale,
    )
    // Never the address: it names the provider and often carries the account.
    val helpText = errorText ?: stringResource(
        if (portalGuide) R.string.settings_epg_sources_portal_guide else R.string.settings_epg_sources_row_help,
    )
    SettingsInnerRow(
        icon = OwnTVIcon.EPG,
        title = source.name,
        line = epgSourceLine(source, count, activeSync, errorText, locale),
        value = epgActionStatus(deleting, activeSync)?.let { SettingValue.Action(it) },
        onClick = {},
        modifier = Modifier
            .then(if (rowFocus != null) Modifier.focusRequester(rowFocus) else Modifier)
            .onFocusChanged { if (it.isFocused) onFocused() },
        help = SettingHelp(source.name, listOfNotNull(helpText, priorityHelp).joinToString("\n\n"), facts = facts),
        actions = epgSourceActions(deleting, syncState, orderActions, onResync, onCancelSync, onEdit, onDelete),
        badge = epgRowBadge(source, activeSync != null, deleting),
    )
}

@Composable
private fun epgActionStatus(deleting: Boolean, activeSync: EpgSyncState.Syncing?): String? {
    if (deleting) return stringResource(R.string.settings_epg_sources_deleting)
    if (activeSync == null) return null
    val syncPercent = if (activeSync.baseProgrammes > 0 && activeSync.programmes > 0) {
        ((activeSync.programmes.toLong() * 100) / activeSync.baseProgrammes).toInt().coerceAtMost(99)
    } else null
    return syncPercent?.let { stringResource(R.string.settings_epg_sources_syncing_percent, it) }
        ?: stringResource(R.string.settings_epg_sources_syncing_label)
}

@Composable
private fun epgRowBadge(source: EpgSource, syncing: Boolean, deleting: Boolean): SettingsBadge? {
    val context = LocalContext.current
    return epgSyncBadge(
        lastSyncAt = source.lastSyncAt,
        lastError = source.lastError,
        syncing = syncing,
        deleting = deleting,
        failedLabel = stringResource(R.string.settings_epg_badge_failed),
        notSyncedLabel = stringResource(R.string.settings_epg_badge_not_synced),
        formatTime = { formatSystemTime(context, it) },
        formatDayMonth = { formatBestDate(context, EPG_DATE_SKELETON, it) },
    )
}

@Composable
private fun epgFactLabels(): EpgFactLabels = EpgFactLabels(
    channels = stringResource(R.string.content_channel_overlay_title),
    programmes = stringResource(R.string.content_key_programmes),
    catchup = stringResource(R.string.content_catchup),
    lastSync = stringResource(R.string.settings_epg_fact_last_sync),
    autoRefresh = stringResource(R.string.setup_auto_refresh),
    priority = stringResource(R.string.settings_epg_fact_priority),
)

/** The line under a guide's name: live sync progress, the error's words, or short channel and program counts. */
@Composable
private fun epgSourceLine(
    source: EpgSource,
    count: Triple<Int, Int, Int>?,
    activeSync: EpgSyncState.Syncing?,
    errorText: String?,
    locale: Locale,
): String? = when {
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
    errorText != null -> errorText
    count != null && (count.first > 0 || count.second > 0) -> {
        val channels = count.first.takeIf { it > 0 }?.let {
            pluralStringResource(R.plurals.sync_count_channels, it, formatFactNumber(it, locale))
        }
        val programmes = count.second.takeIf { it > 0 }?.let {
            pluralStringResource(R.plurals.settings_epg_line_programmes, it, formatFactNumber(it, locale))
        }
        listOfNotNull(channels, programmes).joinToString(stringResource(R.string.content_epg_bits_separator))
    }
    source.lastSyncAt != null -> stringResource(R.string.settings_epg_sources_status_synced)
    else -> null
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
            about = stringResource(R.string.settings_action_guide_resync_help).takeUnless { syncState.isActive },
        ),
        StageAction(OwnTVIcon.PENCIL, stringResource(R.string.common_edit), onEdit, about = stringResource(R.string.settings_action_edit_help)),
    ) + orderActions + StageAction(OwnTVIcon.TRASH, stringResource(R.string.common_delete), onDelete, danger = true, about = stringResource(R.string.settings_epg_sources_delete_message))
}
