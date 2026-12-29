package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.model.isRetired
import tv.own.owntv.core.settings.PlaylistAutoRefresh
import tv.own.owntv.core.settings.PlaylistRefresh
import tv.own.owntv.core.sync.SyncCounts
import tv.own.owntv.core.sync.SyncProgressCounts
import tv.own.owntv.core.sync.resyncProgressPercent
import tv.own.owntv.core.sync.work.CatalogSyncState
import tv.own.owntv.features.settings.page.BadgeTone
import tv.own.owntv.features.settings.page.SettingsBadge
import tv.own.owntv.features.settings.page.SettingsInnerRow
import tv.own.owntv.features.setup.playlistAutoRefreshLabel
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.breakdownText
import tv.own.owntv.ui.components.displayText
import tv.own.owntv.ui.shared.format.westernDigits
import java.text.NumberFormat
import java.util.Locale

internal data class PlaylistFactLabels(
    val type: String,
    val channels: String,
    val movies: String,
    val series: String,
    val expiry: String,
    val autoRefresh: String,
)

/** Formats a positive count with the locale's grouping separator and Western digits. */
internal fun formatFactNumber(count: Int, locale: Locale = Locale.getDefault()): String =
    NumberFormat.getIntegerInstance(locale).format(count).westernDigits()

/** Builds the end-panel facts for one playlist; omits unknown values and never includes an address. */
internal fun buildPlaylistFacts(
    typeName: String?,
    channels: Int,
    movies: Int,
    series: Int,
    expiry: String?,
    autoRefreshLabel: String?,
    labels: PlaylistFactLabels,
    locale: Locale = Locale.getDefault(),
): List<SettingFact> = buildList {
    if (!typeName.isNullOrBlank()) add(SettingFact(OwnTVIcon.INFO, labels.type, typeName))
    if (channels > 0) add(SettingFact(OwnTVIcon.LIVE_TV, labels.channels, formatFactNumber(channels, locale)))
    if (movies > 0) add(SettingFact(OwnTVIcon.MOVIES, labels.movies, formatFactNumber(movies, locale)))
    if (series > 0) add(SettingFact(OwnTVIcon.SERIES, labels.series, formatFactNumber(series, locale)))
    if (!expiry.isNullOrBlank()) add(SettingFact(OwnTVIcon.CALENDAR, labels.expiry, expiry.trim()))
    if (!autoRefreshLabel.isNullOrBlank()) add(SettingFact(OwnTVIcon.REFRESH, labels.autoRefresh, autoRefreshLabel))
}

@Composable
internal fun SourceRow(
    source: SourceEntity,
    autoRefresh: PlaylistRefresh,
    isDefault: Boolean,
    expiry: String?,
    counts: SyncCounts?,
    syncState: CatalogSyncState,
    isDeleting: Boolean,
    rowFocus: FocusRequester?,
    onFocused: () -> Unit,
    onEdit: () -> Unit,
    onTest: () -> Unit,
    onResync: () -> Unit,
    onProblems: () -> Unit,
    onCleanNames: () -> Unit,
    onCancelSync: () -> Unit,
    onDelete: () -> Unit,
) {
    val activeSync = syncState as? CatalogSyncState.Syncing
    val activeCounts = activeSync?.countsLabel(source.type, counts)
    val typeName = sourceTypeName(source.type)
    val visibleCounts = if (activeSync == null) counts?.breakdownText() else activeCounts?.displayText()
    val refreshLabel = if (autoRefresh.mode != PlaylistAutoRefresh.OFF) playlistAutoRefreshLabel(autoRefresh) else null
    val line = sourceRowLine(activeSync != null, visibleCounts, refreshLabel)
    val status = sourceRowStatus(isDeleting, activeSync)
    val locale = LocalConfiguration.current.locales[0]
    val facts = buildPlaylistFacts(
        typeName = typeName,
        channels = if (activeSync != null) activeCounts?.live ?: 0 else counts?.channels ?: 0,
        movies = if (activeSync != null) activeCounts?.movies ?: 0 else counts?.movies ?: 0,
        series = if (activeSync != null) activeCounts?.series ?: 0 else counts?.series ?: 0,
        expiry = expiry,
        autoRefreshLabel = refreshLabel,
        labels = playlistFactLabels(),
        locale = locale,
    )
    val helpText = stringResource(
        if (isDeleting) R.string.settings_sources_removing_detail else R.string.settings_sources_row_help,
    )
    SettingsInnerRow(
        icon = OwnTVIcon.PLAYLIST,
        title = source.name,
        line = line.ifBlank { typeName },
        value = status?.let { SettingValue.Action(it) },
        onClick = {},
        modifier = Modifier
            .then(if (rowFocus != null) Modifier.focusRequester(rowFocus) else Modifier)
            .onFocusChanged { if (it.isFocused) onFocused() },
        help = SettingHelp(source.name, helpText, facts = facts),
        actions = sourceRowActions(source, syncState, isDeleting, onResync, onCancelSync, onEdit, onTest, onProblems, onCleanNames, onDelete),
        badge = if (isDefault) SettingsBadge(stringResource(R.string.settings_sources_default), BadgeTone.ACCENT) else null,
    )
}

@Composable
private fun sourceRowLine(syncing: Boolean, visibleCounts: String?, refreshLabel: String?): String {
    val sep = stringResource(R.string.settings_sources_details_separator)
    // The row's line: counts and refresh. The address is shown nowhere: it often carries the account.
    return buildList {
        if (!visibleCounts.isNullOrBlank()) add(visibleCounts)
        else if (syncing) add(stringResource(R.string.settings_sources_preparing_detail))
        if (refreshLabel != null) add(stringResource(R.string.settings_sources_auto_refresh, refreshLabel))
    }.joinToString(sep)
}

@Composable
private fun sourceRowStatus(isDeleting: Boolean, activeSync: CatalogSyncState.Syncing?): String? = when {
    isDeleting -> stringResource(R.string.settings_sources_deleting)
    activeSync != null -> resyncProgressPercent(activeSync.baseItemCount, activeSync.totalProcessed)
        ?.let { stringResource(R.string.sync_progress_percent, it) } ?: stringResource(R.string.sync_progress_syncing)
    else -> null
}

@Composable
private fun sourceTypeName(type: SourceType): String = stringResource(
    when (type) {
        SourceType.XTREAM -> R.string.setup_xtream
        SourceType.M3U -> R.string.setup_m3u
        SourceType.STALKER -> R.string.setup_stalker_mac
        SourceType.JELLYFIN -> R.string.settings_sources_type_retired
        SourceType.LOCAL_BACKUP -> R.string.settings_sources_backup
    },
)

@Composable
private fun playlistFactLabels(): PlaylistFactLabels = PlaylistFactLabels(
    type = stringResource(R.string.settings_source_type),
    channels = stringResource(R.string.content_channel_overlay_title),
    movies = stringResource(R.string.setup_movies),
    series = stringResource(R.string.setup_series),
    expiry = stringResource(R.string.settings_sources_fact_expiry),
    autoRefresh = stringResource(R.string.setup_auto_refresh),
)

@Composable
private fun sourceRowActions(
    source: SourceEntity,
    syncState: CatalogSyncState,
    isDeleting: Boolean,
    onResync: () -> Unit,
    onCancelSync: () -> Unit,
    onEdit: () -> Unit,
    onTest: () -> Unit,
    onProblems: () -> Unit,
    onCleanNames: () -> Unit,
    onDelete: () -> Unit,
): List<StageAction> {
    val delete = StageAction(OwnTVIcon.TRASH, stringResource(R.string.settings_sources_delete), onDelete, danger = true, about = stringResource(R.string.settings_sources_delete_message))
    if (isDeleting) return emptyList()
    if (source.type.isRetired) return listOf(delete)
    return listOf(
        // Re-sync first, the action used most, as on the phone. A stray press only opens its choice dialog.
        StageAction(
            OwnTVIcon.REFRESH,
            stringResource(if (syncState.isActive) R.string.settings_sources_cancel else R.string.settings_sources_resync),
            if (syncState.isActive) onCancelSync else onResync,
            about = stringResource(R.string.content_playlist_resync_line).takeUnless { syncState.isActive },
        ),
        StageAction(OwnTVIcon.PENCIL, stringResource(R.string.settings_sources_edit), onEdit, about = stringResource(R.string.settings_action_edit_help)),
        // "Info", not "Test": the expensive measurement lives behind Re-test inside the popup.
        StageAction(OwnTVIcon.INFO, stringResource(R.string.settings_sources_info), onTest, about = stringResource(R.string.settings_action_info_help)),
        StageAction(OwnTVIcon.GEAR, stringResource(R.string.settings_page_source_fix), onProblems, about = stringResource(R.string.settings_action_fix_help)),
        StageAction(OwnTVIcon.SPARKLE, stringResource(R.string.settings_sources_clean_names), onCleanNames, about = stringResource(R.string.settings_sources_clean_names_description)),
        delete,
    )
}

private fun CatalogSyncState.Syncing.countsLabel(sourceType: SourceType, stored: SyncCounts?): SyncProgressCounts? {
    fun visibleCount(active: Boolean, processed: Int, storedCount: Int): Int =
        if (active) processed else storedCount

    val live = visibleCount(liveActive, liveProcessed, stored?.channels ?: 0)
    val movies = visibleCount(moviesActive, moviesProcessed, stored?.movies ?: 0)
    val series = visibleCount(seriesActive, seriesProcessed, stored?.series ?: 0)
    val counts = when (sourceType) {
        SourceType.M3U -> SyncProgressCounts(
            live = live,
            movies = 0,
            series = 0,
            liveActive = true,
            moviesActive = false,
            seriesActive = false,
        )
        SourceType.XTREAM -> SyncProgressCounts(
            live = live,
            movies = movies,
            series = series,
            liveActive = liveActive || live > 0,
            moviesActive = moviesActive || movies > 0,
            seriesActive = seriesActive || series > 0,
        )
        SourceType.LOCAL_BACKUP, SourceType.JELLYFIN -> SyncProgressCounts(
            live = 0,
            movies = 0,
            series = 0,
            liveActive = false,
            moviesActive = false,
            seriesActive = false,
        )
        // Stalker: LIVE + VOD/series all populate.
        SourceType.STALKER -> SyncProgressCounts(
            live = live,
            movies = movies,
            series = series,
            liveActive = liveActive || live > 0,
            moviesActive = moviesActive || movies > 0,
            seriesActive = seriesActive || series > 0,
        )
    }
    return counts.takeIf { it.hasItems }
}
