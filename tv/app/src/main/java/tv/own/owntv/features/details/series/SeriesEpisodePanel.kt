package tv.own.owntv.features.details.series

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import tv.own.owntv.R
import tv.own.owntv.core.content.AirDate
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.jellyfin.isJellyfinCatalogItem
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.features.details.EPISODE_STILL_LIST_SIZE
import tv.own.owntv.features.details.cleanEpisodeTitle
import tv.own.owntv.features.details.rememberEpisodeAirDate
import tv.own.owntv.features.details.shared.DetailsConfirmPanel
import tv.own.owntv.features.details.shared.DetailsHeroFacts
import tv.own.owntv.features.details.shared.DetailsMoreContent
import tv.own.owntv.features.details.shared.PanelText
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.series.episodesUpTo
import tv.own.owntv.features.shell.bulkDownloadMessage
import tv.own.owntv.features.shell.components.vodRuntime
import tv.own.owntv.features.vod.mono.currentMetadataLanguage
import tv.own.owntv.features.vod.mono.rememberEpisodeQualityRank
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.shared.components.EpisodeTitleLine
import tv.own.owntv.ui.shared.components.MonoSidePanelDivider
import tv.own.owntv.ui.shared.components.MonoSidePanelSection
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.components.TechBadge
import tv.own.owntv.ui.shared.details.DetailsFactsResolver
import tv.own.owntv.ui.shared.details.DetailsSection
import tv.own.owntv.ui.shared.details.formatSeasonEpisodeBadge
import tv.own.owntv.ui.shared.details.pickOverview
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import java.time.Instant
import java.time.ZoneOffset

/** An episode's title as the whole page names it: header, Hold-OK panel and details. */
@Composable
internal fun episodeTitle(series: SeriesEntity, ui: SeriesDetailsUi, episodes: SeriesEpisodesUi, episode: EpisodeEntity): String =
    cleanEpisodeTitle(
        episode, series, episodes.metaOf(episode), ui.metadataMode.tmdbWins,
        stringResource(R.string.player_episode_number, episode.episodeNumber),
    )

@Composable
internal fun episodeOverview(ui: SeriesDetailsUi, episodes: SeriesEpisodesUi, episode: EpisodeEntity): String? =
    pickOverview(episode.plot, episodes.metaOf(episode)?.overview, currentMetadataLanguage(), ui.metadataMode.tmdbWins)

internal val EpisodeEntity.code: String get() = formatSeasonEpisodeBadge(seasonNumber, episodeNumber)

/** The panel's rows that open a panel of their own; Back from there returns to the row. */
internal enum class EpisodePanelRow { FIRST, WATCHED_UP_TO, DELETE_SUBTITLES }

/** What the panel asks the page to do; each one closes the panel or opens another over it. */
internal class EpisodePanelActions(
    val onPlayFromStart: () -> Unit,
    val onToggleWatched: () -> Unit,
    val onWatchedUpTo: () -> Unit,
    val onDownload: () -> Unit,
    val onDetails: () -> Unit,
    val onExternal: () -> Unit,
    val onRefetch: () -> Unit,
    val onCheckIntros: () -> Unit,
    val onDeleteSubtitles: () -> Unit,
    val onDismiss: () -> Unit,
)

/** Hold OK on an episode: the few everyday actions first, the rest under "More options", as on the hub's panel. */
@Composable
internal fun EpisodePanel(
    series: SeriesEntity,
    ui: SeriesDetailsUi,
    episodes: SeriesEpisodesUi,
    episode: EpisodeEntity,
    hasSubtitles: Boolean,
    focusOn: EpisodePanelRow,
    actions: EpisodePanelActions,
) {
    val focus = remember { FocusRequester() }
    fun on(row: EpisodePanelRow) = if (row == focusOn) Modifier.focusRequester(focus) else Modifier
    val watched = episode.id in episodes.completed
    val title = episodeTitle(series, ui, episodes, episode)
    MonoSidePanelHost(
        title = title, onBack = actions.onDismiss, initialFocus = focus,
        header = { EpisodePanelHeader(series, ui, episodes, episode, title) },
    ) {
        Item(R.string.content_play_from_start, OwnTVIcon.PLAY, on(EpisodePanelRow.FIRST), actions.onPlayFromStart)
        Item(if (watched) R.string.content_mark_unwatched else R.string.content_mark_watched, OwnTVIcon.CHECK, onClick = actions.onToggleWatched)
        if (episodes.unwatchedUpTo(episode) > 0) {
            Item(R.string.content_mark_watched_up_to, OwnTVIcon.CHECK, on(EpisodePanelRow.WATCHED_UP_TO), actions.onWatchedUpTo)
        }
        if (ui.downloadsAllowed) Item(R.string.content_download, OwnTVIcon.DOWNLOADS, onClick = actions.onDownload)
        Item(R.string.content_episode_details, OwnTVIcon.INFO, onClick = actions.onDetails)
        MonoSidePanelDivider()
        MonoSidePanelSection(
            text = stringResource(R.string.browse_more_options),
            icon = { tint -> OwnTVIcon(OwnTVIcon.LIST, tint, Modifier.size(18.dp)) },
        )
        if (!isJellyfinCatalogItem(episode.streamUrl)) {
            Item(R.string.content_play_external_short, OwnTVIcon.EXTERNAL, onClick = actions.onExternal)
        }
        if (ui.metadataMode.enrich) Item(R.string.content_refetch_tmdb, OwnTVIcon.REFRESH, onClick = actions.onRefetch)
        Item(R.string.content_check_theintrodb, OwnTVIcon.SKIP_NEXT, onClick = actions.onCheckIntros)
        if (hasSubtitles) {
            Item(R.string.content_delete_subtitles, OwnTVIcon.SUBTITLE, on(EpisodePanelRow.DELETE_SUBTITLES), actions.onDeleteSubtitles)
        }
    }
}

@Composable
private fun Item(label: Int, icon: OwnTVIcon, modifier: Modifier = Modifier, onClick: () -> Unit) {
    MonoSidePanelItem(text = stringResource(label), icon = icon, onClick = onClick, modifier = modifier)
}

/** How many episodes "Mark watched up to here" would change. */
internal fun SeriesEpisodesUi.unwatchedUpTo(episode: EpisodeEntity): Int =
    episodesUpTo(all, episode).count { it.id !in completed }

/** The episode's still, `S2 E1 · title` and the show's name. */
@Composable
private fun EpisodePanelHeader(series: SeriesEntity, ui: SeriesDetailsUi, episodes: SeriesEpisodesUi, episode: EpisodeEntity, title: String) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val type = MonoThemeTokens.typography
    val pictures = listOfNotNull(
        MetadataImages.backdrop(episodes.metaOf(episode)?.backdropPath, size = EPISODE_STILL_LIST_SIZE),
        episode.imageUrl, ui.backdropUrl, series.posterUrl,
    ).filter { it.isNotBlank() }
    var failed by remember(pictures) { mutableIntStateOf(0) }
    Column(
        Modifier.fillMaxWidth().padding(start = spacing.sm, end = spacing.sm, top = spacing.xs, bottom = spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        Box(
            Modifier.padding(bottom = spacing.xs).size(STILL_WIDTH, STILL_HEIGHT).clip(MonoThemeTokens.shapes.medium).background(colors.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            val picture = pictures.getOrNull(failed)
            if (picture == null) {
                OwnTVIcon(OwnTVIcon.SERIES, colors.onSurfaceMuted, Modifier.size(24.dp))
            } else {
                AsyncImage(picture, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop, onError = { failed++ })
            }
        }
        EpisodeTitleLine(episode.code, title, type.heading, colors.onBackground)
        MonoText(ui.title, style = type.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val STILL_WIDTH = 144.dp
private val STILL_HEIGHT = 81.dp

/** Asks before "Mark watched up to here", with how many episodes it changes and up to which one. */
@Composable
internal fun WatchedUpToPanel(count: Int, episode: EpisodeEntity, title: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val spacing = MonoThemeTokens.spacing
    DetailsConfirmPanel(
        title = pluralStringResource(R.plurals.content_mark_watched_confirm, count, count),
        confirmLabel = stringResource(R.string.content_mark_watched),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    ) {
        EpisodeTitleLine(
            episode.code, title, MonoThemeTokens.typography.meta, MonoThemeTokens.colors.onSurfaceMuted,
            Modifier.padding(horizontal = spacing.sm),
        )
    }
}

/** Asks before a season or the whole show is queued for download. */
@Composable
internal fun SeriesDownloadPanel(vm: SeriesViewModel) {
    val pending by vm.bulkDownloadAsk.collectAsStateWithLifecycle()
    val ask = pending ?: return
    DetailsConfirmPanel(
        title = pluralStringResource(R.plurals.content_download_episodes_confirm, ask.episodes, ask.episodes),
        confirmLabel = stringResource(R.string.content_download),
        onConfirm = { vm.answerBulkDownload(true) },
        onDismiss = { vm.answerBulkDownload(false) },
    ) { PanelText(bulkDownloadMessage(ask)) }
}

/** "Episode details": the shared "More" page with the episode's own data. */
@Composable
internal fun episodeMoreContent(series: SeriesEntity, ui: SeriesDetailsUi, episodes: SeriesEpisodesUi, episode: EpisodeEntity): DetailsMoreContent {
    val meta = episodes.metaOf(episode)
    val aired = AirDate.of(episode.airDateMs, meta?.airDate)
    val quality = DetailsFactsResolver.qualityBadge(rememberEpisodeQualityRank(series, episode), ui.facts.rip)
    val length = episodes.lengthSecs(episode)?.let { vodRuntime(it) }
    val airDate = rememberEpisodeAirDate(episode, meta)
    return DetailsMoreContent(
        title = episodeTitle(series, ui, episodes, episode),
        logoUrl = null,
        badges = ui.facts.badges.filter { it.ageTier != null } + listOfNotNull(quality?.let { TechBadge(it) }),
        overview = episodeOverview(ui, episodes, episode),
        genres = emptyList(),
        sections = buildList {
            aired?.let { add(DetailsSection.ReleaseDate(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString())) }
            addAll(ui.facts.sections.filterIsInstance<DetailsSection.Provider>())
        },
        factsLine = {
            Column {
                EpisodeTitleLine(episode.code, ui.title, MonoThemeTokens.typography.heading, MonoThemeTokens.colors.onBackground)
                DetailsHeroFacts(genres = emptyList(), rating = meta?.rating, ratingSource = RatingSource.TMDB, length = length, year = airDate)
            }
        },
    )
}
