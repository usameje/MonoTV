package tv.own.owntv.features.details.shared

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoOptionsPanel
import tv.own.owntv.ui.components.mono.PanelAction
import tv.own.owntv.ui.components.mono.PanelPages
import tv.own.owntv.ui.components.mono.PanelRow
import tv.own.owntv.ui.components.mono.all
import tv.own.owntv.ui.components.mono.withActions

/** The ⋯ panel of a film's and a series' page. */
@Composable
internal fun DetailsOptionsPanel(
    title: String,
    pages: PanelPages<PanelRow<DetailsMenuRow>>,
    onRow: (DetailsMenuRow) -> Unit,
    onDismiss: () -> Unit,
    watched: Boolean = false,
    /** The episode "Start over" plays. */
    startOver: String? = null,
) {
    val actions = pages.all().associateWith { row ->
        val (label, icon) = row.look(watched)
        PanelAction(
            key = row.name,
            label = stringResource(label),
            icon = icon,
            value = startOver.takeIf { row == DetailsMenuRow.START_OVER },
            onClick = { onRow(row) },
        )
    }
    MonoOptionsPanel(title = title, pages = pages.withActions(actions), onDismiss = onDismiss)
}

private fun DetailsMenuRow.look(watched: Boolean): Pair<Int, OwnTVIcon> = when (this) {
    DetailsMenuRow.START_OVER -> R.string.common_start_over to OwnTVIcon.REFRESH
    DetailsMenuRow.WATCHED -> (if (watched) R.string.content_mark_unwatched else R.string.content_mark_watched) to OwnTVIcon.CHECK
    DetailsMenuRow.DOWNLOAD_ALL -> R.string.content_download_all_episodes to OwnTVIcon.DOWNLOADS
    DetailsMenuRow.FIX_INFO -> R.string.content_fix_info to OwnTVIcon.SPARKLE
    DetailsMenuRow.REFETCH -> R.string.content_refetch_tmdb to OwnTVIcon.REFRESH
    DetailsMenuRow.SET_NAME -> R.string.content_set_tmdb_name to OwnTVIcon.PENCIL
}
