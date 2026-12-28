package tv.own.owntv.features.details.series

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.features.details.EPISODE_STILL_LIST_SIZE
import tv.own.owntv.features.details.cleanEpisodeTitle
import tv.own.owntv.features.details.rememberEpisodeAirDate
import tv.own.owntv.features.details.shared.DetailsHeroFacts
import tv.own.owntv.features.details.shared.DetailsMoreContent
import tv.own.owntv.features.details.shared.EpisodeMenuRow
import tv.own.owntv.features.details.shared.episodeMenuPages
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.series.episodesUpTo
import tv.own.owntv.features.shell.bulkDownloadMessage
import tv.own.owntv.ui.format.vodRuntime
import tv.own.owntv.features.vod.mono.currentMetadataLanguage
import tv.own.owntv.features.vod.mono.rememberEpisodeQualityRank
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoConfirmDialog
import tv.own.owntv.ui.components.mono.MonoOptionsPanel
import tv.own.owntv.ui.components.mono.PanelAction
import tv.own.owntv.ui.shared.components.EpisodeTitleLine
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.components.TechBadge
import tv.own.owntv.ui.shared.details.DetailsFactsResolver
import tv.own.owntv.ui.shared.details.DetailsSection
import tv.own.owntv.ui.shared.details.formatSeasonEpisodeBadge
import tv.own.owntv.ui.shared.details.pickOverview
import tv.own.owntv.ui.shared.components.monoPanelTitle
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

/** Hold OK on an episode: one page. [focusOn] is the row Back from its own panel returns to. */
@Composable
internal fun EpisodePanel(
    series: SeriesEntity,
    ui: SeriesDetailsUi,
    episodes: SeriesEpisodesUi,
    episode: EpisodeEntity,
    focusOn: EpisodeMenuRow?,
    onRow: (EpisodeMenuRow) -> Unit,
    onDismiss: () -> Unit,
) {
    val watched = episode.id in episodes.completed
    val title = episodeTitle(series, ui, episodes, episode)
    val pages = episodeMenuPages(episodes.unwatchedUpTo(episode), ui.downloadsAllowed)
    val actions = pages.first.associateWith { row ->
        val (label, icon) = row.look(watched)
        PanelAction(row.name, stringResource(label), icon, onClick = { onRow(row) })
    }
    MonoOptionsPanel(
        title = title,
        pages = pages.map(actions::getValue),
        onDismiss = onDismiss,
        startKey = focusOn?.name,
        header = { EpisodePanelHeader(series, ui, episodes, episode, title) },
    )
}

private fun EpisodeMenuRow.look(watched: Boolean): Pair<Int, OwnTVIcon> = when (this) {
    EpisodeMenuRow.FROM_START -> R.string.content_play_from_start to OwnTVIcon.PLAY
    EpisodeMenuRow.WATCHED -> (if (watched) R.string.content_mark_unwatched else R.string.content_mark_watched) to OwnTVIcon.CHECK
    EpisodeMenuRow.WATCHED_UP_TO -> R.string.content_mark_watched_up_to to OwnTVIcon.CHECK
    EpisodeMenuRow.DETAILS -> R.string.content_episode_details to OwnTVIcon.INFO
    EpisodeMenuRow.DOWNLOAD -> R.string.content_download to OwnTVIcon.DOWNLOADS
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
        Modifier.monoPanelTitle(),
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
internal fun WatchedUpToQuestion(count: Int, episode: EpisodeEntity, title: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    MonoConfirmDialog(
        icon = OwnTVIcon.CHECK_CIRCLE,
        title = pluralStringResource(R.plurals.content_mark_watched_confirm, count, count),
        body = null,
        confirmLabel = stringResource(R.string.content_mark_watched),
        onConfirm = onConfirm,
        cancelLabel = stringResource(R.string.common_cancel),
        onCancel = onDismiss,
        focusCancel = true,
    ) { EpisodeTitleLine(episode.code, title, MonoThemeTokens.typography.body, MonoThemeTokens.colors.onSurfaceMuted) }
}

/** Asks before a season or the whole show is queued for download. */
@Composable
internal fun SeriesDownloadQuestion(vm: SeriesViewModel) {
    val pending by vm.bulkDownloadAsk.collectAsStateWithLifecycle()
    val ask = pending ?: return
    MonoConfirmDialog(
        icon = OwnTVIcon.DOWNLOADS,
        title = pluralStringResource(R.plurals.content_download_episodes_confirm, ask.episodes, ask.episodes),
        body = bulkDownloadMessage(ask),
        confirmLabel = stringResource(R.string.content_download),
        onConfirm = { vm.answerBulkDownload(true) },
        cancelLabel = stringResource(R.string.common_cancel),
        onCancel = { vm.answerBulkDownload(false) },
        focusCancel = true,
    )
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
        overview = episodeOverview(ui, episodes, episode),
        genres = emptyList(),
        sections = buildList {
            aired?.let { add(DetailsSection.ReleaseDate(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString())) }
            addAll(ui.facts.sections.filterIsInstance<DetailsSection.Provider>())
        },
        factsLine = {
            Column {
                EpisodeTitleLine(episode.code, ui.title, MonoThemeTokens.typography.heading, MonoThemeTokens.colors.onBackground)
                DetailsHeroFacts(
                    genres = emptyList(), rating = meta?.rating, ratingSource = RatingSource.TMDB, length = length, year = airDate,
                    badges = ui.facts.badges.filter { it.ageTier != null } + listOfNotNull(quality?.let { TechBadge(it) }),
                )
            }
        },
    )
}
