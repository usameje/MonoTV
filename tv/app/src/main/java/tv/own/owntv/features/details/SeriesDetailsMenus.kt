package tv.own.owntv.features.details

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.database.dao.LinkedSubtitle
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.jellyfin.isJellyfinCatalogItem
import tv.own.owntv.core.menu.CHECK_THEINTRODB_ACTION
import tv.own.owntv.core.menu.DOWNLOAD_ACTION
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.model.ContentMenu
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.settings.TheIntroDbCheckRequests
import tv.own.owntv.features.shell.components.VodGroupDetails
import tv.own.owntv.features.shell.components.VodGroupLibrary
import tv.own.owntv.features.shell.components.VodGroupWatch
import tv.own.owntv.features.shell.mono.MonoShellTheme
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.MenuAction
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.longPressMenuGuard
import tv.own.owntv.ui.components.mono.MonoMenuChoiceRow
import tv.own.owntv.ui.components.mono.MonoMenuGroupLabel
import tv.own.owntv.ui.components.mono.MonoMenuHeader
import tv.own.owntv.ui.components.mono.MonoMenuItem
import tv.own.owntv.ui.components.mono.MonoMenuPanel
import tv.own.owntv.ui.components.mono.MonoVodOptionsMenu
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.format.localizedInteger
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

@Composable
internal fun SeriesOptionsPopup(
    series: SeriesEntity,
    displayTitle: String,
    posterUrl: String?,
    year: String?,
    categoryName: String?,
    seriesMeta: MetadataCacheEntity?,
    metadataMode: MetadataMode,
    isFavorite: Boolean,
    vm: SeriesViewModel,
    toast: InAppToastState,
    onDismiss: () -> Unit,
    onTrailer: (String) -> Unit,
    onDetails: () -> Unit,
    onSetTmdb: () -> Unit,
) {
    val sep = stringResource(R.string.content_epg_bits_separator)
    val trailerKey = if (metadataMode.enrich) seriesMeta?.trailerKey else null
    val inHistory by produceState(false, series.id) { value = vm.isInHistory(series) }
    val actions = rememberSeriesMenuActions(
        series = series,
        seriesMeta = seriesMeta,
        metadataMode = metadataMode,
        isFavorite = isFavorite,
        trailerKey = trailerKey,
        vm = vm,
        toast = toast,
        onDismiss = onDismiss,
        onTrailer = onTrailer,
        onDetails = onDetails,
        onSetTmdb = onSetTmdb,
    )
    MonoVodOptionsMenu(
        title = displayTitle,
        subtitle = listOfNotNull(year, categoryName).joinToString(sep).ifBlank { null },
        posterUrl = posterUrl,
        menu = ContentMenu.SERIES,
        actions = actions,
        disabled = setOfNotNull(
            DetailsMenuKeys.PLAY_TRAILER.takeIf { trailerKey == null },
            DetailsMenuKeys.REMOVE_HISTORY.takeIf { !inHistory },
            DetailsMenuKeys.TMDB_DETAILS.takeIf { !(metadataMode.enrich && seriesMeta != null) },
        ),
        onDismiss = onDismiss,
        firstFocusKey = DetailsMenuKeys.FAVOURITE,
    )
}

@Composable
private fun rememberSeriesMenuActions(
    series: SeriesEntity,
    seriesMeta: MetadataCacheEntity?,
    metadataMode: MetadataMode,
    isFavorite: Boolean,
    trailerKey: String?,
    vm: SeriesViewModel,
    toast: InAppToastState,
    onDismiss: () -> Unit,
    onTrailer: (String) -> Unit,
    onDetails: () -> Unit,
    onSetTmdb: () -> Unit,
): List<MenuAction> {
    val refetchingMsg = stringResource(R.string.content_refetching_tmdb)
    return buildList {
        add(MenuAction(DetailsMenuKeys.PLAY_TRAILER, stringResource(R.string.content_play_trailer), OwnTVIcon.PLAY_CIRCLE, group = VodGroupWatch) {
            trailerKey?.let(onTrailer)
        })
        add(MenuAction(DetailsMenuKeys.FAVOURITE, stringResource(if (isFavorite) R.string.content_remove_favourite else R.string.content_add_favourite), OwnTVIcon.FAVORITE, group = VodGroupLibrary) {
            vm.toggleFavorite(series); onDismiss()
        })
        add(MenuAction(DOWNLOAD_ACTION, stringResource(R.string.content_download_all_episodes), OwnTVIcon.DOWNLOADS, group = VodGroupLibrary) {
            vm.askBulkDownload(series, null); onDismiss()
        })
        add(MenuAction(DetailsMenuKeys.REMOVE_HISTORY, stringResource(R.string.content_remove_history), OwnTVIcon.HISTORY, group = VodGroupLibrary) {
            vm.removeFromHistory(series.id); onDismiss()
        })
        add(MenuAction(DetailsMenuKeys.TMDB_DETAILS, stringResource(R.string.content_series_details), OwnTVIcon.INFO, group = VodGroupDetails) {
            if (seriesMeta != null) onDetails()
        })
        if (metadataMode.enrich) {
            add(MenuAction(DetailsMenuKeys.REFETCH_TMDB, stringResource(R.string.content_refetch_tmdb), OwnTVIcon.REFRESH, group = VodGroupDetails) {
                onDismiss(); toast.show(refetchingMsg); vm.refetchSeriesMeta(series)
            })
            add(MenuAction(DetailsMenuKeys.SET_TMDB_NAME, stringResource(R.string.content_set_tmdb_name), OwnTVIcon.PENCIL, group = VodGroupDetails) {
                onSetTmdb()
            })
        }
        add(MenuAction(CHECK_THEINTRODB_ACTION, stringResource(R.string.content_check_theintrodb), OwnTVIcon.SKIP_NEXT, group = VodGroupDetails) {
            onDismiss(); TheIntroDbCheckRequests.series(series)
        })
    }
}

@Composable
internal fun EpisodeOptionsPopup(
    series: SeriesEntity,
    seriesTitle: String,
    ep: EpisodeEntity,
    epTitle: String,
    stillUrl: String?,
    cacheForEp: MetadataCacheEntity?,
    watched: Boolean,
    alreadyDownloaded: Boolean,
    subs: List<LinkedSubtitle>,
    metadataMode: MetadataMode,
    vm: SeriesViewModel,
    toast: InAppToastState,
    onDismiss: () -> Unit,
    onPlayFullscreen: (EpisodeEntity) -> Unit,
    onDetails: () -> Unit,
    onDeleteSubs: () -> Unit,
) {
    val sep = stringResource(R.string.content_epg_bits_separator)
    val seasonLabel = if (ep.seasonNumber == 0) {
        stringResource(R.string.content_season_specials)
    } else {
        stringResource(R.string.content_season, ep.seasonNumber)
    }
    val actions = rememberEpisodeMenuActions(
        series = series, ep = ep, cacheForEp = cacheForEp, watched = watched,
        alreadyDownloaded = alreadyDownloaded, subs = subs, metadataMode = metadataMode,
        vm = vm, toast = toast, onDismiss = onDismiss, onPlayFullscreen = onPlayFullscreen,
        onDetails = onDetails, onDeleteSubs = onDeleteSubs,
    )
    MonoVodOptionsMenu(
        title = stringResource(R.string.content_episode_numbered, localizedInteger(ep.episodeNumber, grouping = false), epTitle),
        subtitle = seriesTitle + sep + seasonLabel,
        posterUrl = stillUrl,
        menu = ContentMenu.EPISODE,
        actions = actions,
        disabled = setOfNotNull(
            DetailsMenuKeys.TMDB_DETAILS.takeIf { !(metadataMode.enrich && cacheForEp != null) },
            DetailsMenuKeys.DELETE_SUBTITLES.takeIf { subs.isEmpty() },
        ),
        onDismiss = onDismiss,
        artWidth = 72.dp,
        artHeight = 40.dp,
        firstFocusKey = DOWNLOAD_ACTION,
    )
}

@Composable
private fun rememberEpisodeMenuActions(
    series: SeriesEntity,
    ep: EpisodeEntity,
    cacheForEp: MetadataCacheEntity?,
    watched: Boolean,
    alreadyDownloaded: Boolean,
    subs: List<LinkedSubtitle>,
    metadataMode: MetadataMode,
    vm: SeriesViewModel,
    toast: InAppToastState,
    onDismiss: () -> Unit,
    onPlayFullscreen: (EpisodeEntity) -> Unit,
    onDetails: () -> Unit,
    onDeleteSubs: () -> Unit,
): List<MenuAction> {
    val alreadyMsg = stringResource(R.string.content_already_downloaded)
    val refetchingMsg = stringResource(R.string.content_refetching_tmdb)
    return buildList {
        add(MenuAction(DetailsMenuKeys.PLAY_START, stringResource(R.string.content_play_from_start), OwnTVIcon.PLAY, group = VodGroupWatch) {
            onDismiss(); vm.playEpisode(ep, 0); onPlayFullscreen(ep)
        })
        if (!isJellyfinCatalogItem(ep.streamUrl)) {
            add(MenuAction(DetailsMenuKeys.PLAY_EXTERNAL, stringResource(R.string.content_play_external_short), OwnTVIcon.EXTERNAL, group = VodGroupWatch) {
                onDismiss(); vm.playEpisodeExternal(ep)
            })
        }
        add(MenuAction(DOWNLOAD_ACTION, stringResource(R.string.content_download), OwnTVIcon.DOWNLOADS, group = VodGroupLibrary) {
            onDismiss(); if (alreadyDownloaded) toast.show(alreadyMsg) else vm.downloadEpisode(ep)
        })
        add(MenuAction(DetailsMenuKeys.MARK_WATCHED, stringResource(if (watched) R.string.content_mark_unwatched else R.string.content_mark_watched), OwnTVIcon.CHECK, group = VodGroupLibrary) {
            onDismiss(); if (watched) vm.markEpisodeUnwatched(ep) else vm.markEpisodeWatched(ep)
        })
        add(MenuAction(DetailsMenuKeys.TMDB_DETAILS, stringResource(R.string.content_episode_details), OwnTVIcon.INFO, group = VodGroupDetails) {
            if (metadataMode.enrich && cacheForEp != null) onDetails()
        })
        if (metadataMode.enrich) {
            add(MenuAction(DetailsMenuKeys.REFETCH_TMDB, stringResource(R.string.content_refetch_tmdb), OwnTVIcon.REFRESH, group = VodGroupDetails) {
                onDismiss(); toast.show(refetchingMsg); vm.refetchEpisodeMeta(series, ep)
            })
        }
        add(MenuAction(CHECK_THEINTRODB_ACTION, stringResource(R.string.content_check_theintrodb), OwnTVIcon.SKIP_NEXT, group = VodGroupDetails) {
            onDismiss(); TheIntroDbCheckRequests.series(series, ep)
        })
        add(MenuAction(DetailsMenuKeys.DELETE_SUBTITLES, stringResource(R.string.content_delete_subtitles), OwnTVIcon.SUBTITLE, group = VodGroupDetails) {
            if (subs.isNotEmpty()) onDeleteSubs()
        })
    }
}

@Composable
internal fun SeriesOrderPopup(
    seriesOrder: SeriesViewModel.SeriesOrder,
    hideWatched: Boolean,
    onSetOrder: (Boolean, Boolean) -> Unit,
    onToggleHideWatched: () -> Unit,
    onDismiss: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }
    val locale = LocalConfiguration.current.locales[0]
    val choices = listOf(stringResource(R.string.content_oldest_first), stringResource(R.string.content_newest_first))
    BackHandler { onDismiss() }
    OwnTVPopup(onDismissRequest = onDismiss, stageLayout = true, stageScaled = false) {
        MonoShellTheme {
            val colors = MonoThemeTokens.colors
            val spacing = MonoThemeTokens.spacing
            Box(
                Modifier.fillMaxSize().background(colors.scrim).longPressMenuGuard(),
                contentAlignment = Alignment.CenterEnd,
            ) {
                MonoMenuPanel(
                    Modifier
                        .padding(end = spacing.tvSafeHorizontal, top = spacing.tvSafeVertical, bottom = spacing.tvSafeVertical)
                        .width(340.dp)
                        .verticalScroll(rememberScrollState())
                        .trapAllFocusExit()
                        .focusGroup(),
                ) {
                    MonoMenuHeader(stringResource(R.string.content_episode_order), stringResource(R.string.content_episode_order_hint))
                    MonoMenuGroupLabel(stringResource(R.string.content_seasons).uppercase(locale))
                    MonoMenuChoiceRow(choices, if (seriesOrder.seasonsDescending) 1 else 0, { onSetOrder(it == 1, seriesOrder.episodesDescending) })
                    MonoMenuGroupLabel(stringResource(R.string.content_episodes).uppercase(locale))
                    MonoMenuChoiceRow(choices, if (seriesOrder.episodesDescending) 1 else 0, { onSetOrder(seriesOrder.seasonsDescending, it == 1) }, focusRequester = focus)
                    MonoMenuGroupLabel(stringResource(R.string.content_menu_group_show).uppercase(locale))
                    MonoMenuItem(
                        text = stringResource(R.string.content_hide_watched_episodes),
                        icon = OwnTVIcon.EYE_OFF,
                        value = stringResource(if (hideWatched) R.string.common_on else R.string.common_off),
                        onClick = onToggleHideWatched,
                    )
                }
            }
        }
    }
}

/** Near-opaque Mono dropdown dialog for choosing a series season. */
@Composable
internal fun SeriesSeasonPickerPopup(
    seasons: List<Int>,
    activeSeason: Int,
    episodes: List<EpisodeEntity>,
    onSelectSeason: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }
    BackHandler { onDismiss() }
    OwnTVPopup(onDismissRequest = onDismiss, stageLayout = true, stageScaled = false) {
        MonoShellTheme {
            val colors = MonoThemeTokens.colors
            Box(
                Modifier.fillMaxSize().background(colors.scrim).longPressMenuGuard(),
                contentAlignment = Alignment.Center,
            ) {
                MonoMenuPanel(
                    Modifier
                        .width(340.dp)
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState())
                        .trapAllFocusExit()
                        .focusGroup(),
                ) {
                    MonoMenuHeader(stringResource(R.string.details_select_season))
                    val targetSeason = activeSeason.takeIf { it in seasons } ?: seasons.firstOrNull()
                    seasons.forEach { season ->
                        val count = localizedInteger(episodes.count { it.seasonNumber == season }, grouping = false).westernDigits()
                        val label = if (season == 0) {
                            stringResource(R.string.content_season_specials)
                        } else {
                            stringResource(R.string.content_season, season).westernDigits()
                        }
                        MonoMenuItem(
                            text = label,
                            value = count,
                            checked = season == activeSeason,
                            onClick = { onSelectSeason(season) },
                            modifier = if (season == targetSeason) Modifier.focusRequester(focus) else Modifier,
                        )
                    }
                }
            }
        }
    }
}
