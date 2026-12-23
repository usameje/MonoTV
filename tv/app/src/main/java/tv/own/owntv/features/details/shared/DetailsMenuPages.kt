package tv.own.owntv.features.details.shared

import tv.own.owntv.ui.components.mono.PanelPages
import tv.own.owntv.ui.components.mono.PanelRow
import tv.own.owntv.ui.components.mono.joined
import tv.own.owntv.ui.components.mono.panelPages

/** What the ⋯ panel of a film's or a series' page can hold; [FIX_INFO] opens the rows joined under it. */
internal enum class DetailsMenuRow { START_OVER, WATCHED, DOWNLOAD_ALL, FIX_INFO, REFETCH, SET_NAME }

/**
 * The ⋯ panel's rows; what the hero has a button for is not repeated. Empty when there is nothing to offer, and
 * then the page has no ⋯.
 */
internal fun detailsMenuPages(film: Boolean, resumable: Boolean, downloadAll: Boolean, enrich: Boolean): PanelPages<PanelRow<DetailsMenuRow>> =
    panelPages(
        listOfNotNull(
            PanelRow(DetailsMenuRow.START_OVER).takeIf { resumable },
            PanelRow(DetailsMenuRow.WATCHED).takeIf { film },
            PanelRow(DetailsMenuRow.DOWNLOAD_ALL).takeIf { downloadAll },
            joined(DetailsMenuRow.FIX_INFO, if (enrich) listOf(DetailsMenuRow.REFETCH, DetailsMenuRow.SET_NAME) else emptyList()),
        ),
        emptyList(),
    )

/** What the hold-OK panel of an episode can hold. */
internal enum class EpisodeMenuRow { FROM_START, WATCHED, WATCHED_UP_TO, DETAILS, DOWNLOAD }

/** An episode's one page. "Watched up to here" is there while it would change something. */
internal fun episodeMenuPages(unwatchedUpTo: Int, downloads: Boolean): PanelPages<EpisodeMenuRow> = panelPages(
    EpisodeMenuRow.entries.filter {
        when (it) {
            EpisodeMenuRow.WATCHED_UP_TO -> unwatchedUpTo > 0
            EpisodeMenuRow.DOWNLOAD -> downloads
            else -> true
        }
    },
    emptyList(),
)
