package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.metadata.MetadataConfig
import tv.own.owntv.core.model.HomeRow
import tv.own.owntv.core.trending.TrendingAvailability
import tv.own.owntv.ui.components.OwnTVIcon

/**
 * Settings › Layout › Home screen: which of Home's own rows show (Now trending, Continue watching for
 * films and for series, favourite channels), then Android TV home.
 */
@Composable
fun HomeSettingsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: HomeSettingsViewModel = koinViewModel()
    val settingsVm: SettingsViewModel = koinViewModel()
    val config by vm.config.collectAsStateWithLifecycle()
    val trendingAvailability by vm.trendingAvailability.collectAsStateWithLifecycle()
    val metadataMode by settingsVm.metadataMode.collectAsStateWithLifecycle()
    val metadataTier by settingsVm.metadataTier.collectAsStateWithLifecycle()
    val androidTvHomeEnabled by settingsVm.androidTvHomeEnabled.collectAsStateWithLifecycle()
    val tvHomeRefresh by settingsVm.tvHomeRefresh.collectAsStateWithLifecycle()
    val trendingEnabled = HomeRow.TRENDING !in config.hidden
    val trendingStatus = trendingStatusText(
        hidden = !trendingEnabled,
        availability = trendingAvailability,
        missingTmdbKey = metadataMode.enrich && metadataTier == MetadataConfig.Tier.DISABLED,
    )

    val rowsFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(60); runCatching { rowsFocus.requestFocus() } }

    val layout = stringResource(R.string.settings_group_layout)
    val rowCount = 1 + SWITCH_ROWS.size
    StageFullPage(
        parents = listOf(layout),
        title = stringResource(R.string.settings_home_screen),
        count = pluralStringResource(R.plurals.settings_home_row_count, rowCount, rowCount),
        onBack = onBack,
        modifier = modifier,
        rowsFocus = rowsFocus,
    ) {
        StageSettingsHeading(stringResource(R.string.home_row_now_trending), null, first = true)
        val trendingTitle = stringResource(R.string.home_row_now_trending)
        val trendingValue = SettingValue.Switch(trendingEnabled)
        StageSettingRow(
            icon = OwnTVIcon.STAR,
            title = trendingTitle,
            desc = trendingStatus,
            value = trendingValue,
            onClick = { vm.setRowHidden(HomeRow.TRENDING, trendingEnabled) },
            help = settingHelp(null, trendingTitle, stringResource(R.string.home_row_trending_description), trendingValue, pinnable = false),
        )
        StageSettingsHeading(stringResource(R.string.settings_sections), SWITCH_ROWS.size)
        SWITCH_ROWS.forEach { (row, icon) ->
            val hidden = row in config.hidden
            HomeSwitchRow(icon, row.titleRes, row.descriptionRes, !hidden) { vm.setRowHidden(row, !hidden) }
        }

        StageSettingsHeading(stringResource(R.string.settings_android_tv_home), if (androidTvHomeEnabled) 2 else 1)
        HomeSwitchRow(OwnTVIcon.HISTORY, R.string.settings_android_tv_home, R.string.settings_android_tv_home_description, androidTvHomeEnabled) {
            settingsVm.setAndroidTvHomeEnabled(!androidTvHomeEnabled)
        }
        if (androidTvHomeEnabled) {
            val refreshTitle = stringResource(R.string.settings_refresh_now)
            val refreshValue = when (tvHomeRefresh) {
                SettingsViewModel.TvHomeRefresh.REFRESHING -> SettingValue.Action(stringResource(R.string.settings_rebuilding))
                SettingsViewModel.TvHomeRefresh.DONE -> SettingValue.Action(stringResource(R.string.settings_done_check))
                else -> null
            }
            val refreshDesc = stringResource(R.string.settings_refresh_description)
            StageSettingRow(
                icon = OwnTVIcon.REFRESH,
                title = refreshTitle,
                desc = refreshDesc,
                value = refreshValue,
                onClick = { if (tvHomeRefresh == SettingsViewModel.TvHomeRefresh.IDLE) settingsVm.refreshAndroidTvHome() },
                help = SettingHelp(refreshTitle, refreshDesc, hints = settingHints(null, pinnable = false)),
            )
        }
    }
}

@Composable
private fun HomeSwitchRow(icon: OwnTVIcon, titleRes: Int, descRes: Int, on: Boolean, onClick: () -> Unit) {
    val title = stringResource(titleRes)
    val desc = stringResource(descRes)
    val value = SettingValue.Switch(on)
    StageSettingRow(
        icon = icon,
        title = title,
        desc = desc,
        value = value,
        onClick = onClick,
        help = settingHelp(null, title, desc, value, pinnable = false),
    )
}

/** The rows besides Now trending that the user can switch off. */
private val SWITCH_ROWS = listOf(
    HomeRow.CONTINUE_MOVIES to OwnTVIcon.MOVIES,
    HomeRow.CONTINUE_SERIES to OwnTVIcon.SERIES,
    HomeRow.FAVORITE_CHANNELS to OwnTVIcon.FAVORITE,
)

private val HomeRow.titleRes: Int get() = when (this) {
    HomeRow.CONTINUE_MOVIES -> R.string.home_row_continue_movies
    HomeRow.CONTINUE_SERIES -> R.string.home_row_continue_series
    else -> R.string.home_row_favorite_channels
}

private val HomeRow.descriptionRes: Int get() = when (this) {
    HomeRow.CONTINUE_MOVIES -> R.string.home_row_continue_movies_description
    HomeRow.CONTINUE_SERIES -> R.string.home_row_continue_series_description
    else -> R.string.home_row_favorite_description
}

@Composable
private fun trendingStatusText(hidden: Boolean, availability: TrendingAvailability, missingTmdbKey: Boolean): String = when {
    hidden -> stringResource(R.string.settings_trending_status_off)
    availability == TrendingAvailability.Building -> stringResource(R.string.settings_trending_status_building)
    availability == TrendingAvailability.MetadataDisabled -> stringResource(
        if (missingTmdbKey) R.string.settings_trending_status_missing_key else R.string.settings_trending_status_metadata_disabled,
    )
    availability == TrendingAvailability.NoVodScope -> stringResource(R.string.settings_trending_status_no_vod)
    availability == TrendingAvailability.Failed -> stringResource(R.string.settings_trending_status_failed)
    availability == TrendingAvailability.WaitingForSync -> stringResource(R.string.settings_trending_status_waiting)
    availability is TrendingAvailability.BelowThreshold && availability.matched == 0 -> stringResource(
        R.string.settings_trending_status_no_matches,
    )
    availability is TrendingAvailability.BelowThreshold -> pluralStringResource(
        R.plurals.settings_trending_status_below_threshold,
        availability.matched,
        availability.matched,
    )
    availability is TrendingAvailability.Showing && availability.refreshFailed -> pluralStringResource(
        R.plurals.settings_trending_status_showing_refresh_failed,
        availability.count,
        availability.count,
    )
    availability is TrendingAvailability.Showing -> pluralStringResource(
        R.plurals.settings_trending_status_showing,
        availability.count,
        availability.count,
    )
    else -> stringResource(R.string.settings_trending_status_waiting)
}
