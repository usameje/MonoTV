package tv.own.owntv.features.vod.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ContentOrderEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.mono.hasOwnOrder
import tv.own.owntv.features.settings.lock.MenuChangeGate
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoOptionsPanel
import tv.own.owntv.ui.components.mono.PanelAction
import tv.own.owntv.ui.components.mono.all
import tv.own.owntv.ui.components.mono.rememberHiddenNote
import tv.own.owntv.ui.components.mono.withActions

/** The held film or series, as its panel shows it. */
internal class VodOptionsUi(
    val title: String,
    val film: Boolean,
    val favourite: Boolean,
    val watched: Boolean,
    val trailerKey: String?,
    val enrich: Boolean,
    /** The list it was held in. */
    val list: LiveKey,
)

/** What the rows do to the held title; the panel is closed before each of them. */
internal class VodOptionsCalls(
    val onFavorite: () -> Unit,
    val onWatched: () -> Unit,
    val onDownload: () -> Unit,
    val onRemoveHistory: () -> Unit,
    val onChangePlace: () -> Unit,
    val onRefetch: () -> Unit,
    val onHide: () -> Unit,
    /** The stored key of a provider's category; null once it went away. */
    val folderKey: (Long) -> String?,
)

/** Hold OK on a film or a series: rows as [vodMenuPages] has them. */
@Composable
internal fun VodOptionsPanel(ui: VodOptionsUi, railItems: List<LiveRailItem>, calls: VodOptionsCalls, callbacks: MonoMenuCallbacks) {
    val settings: SettingsRepository = koinInject()
    val downloads by settings.activeDownloadsAllowed.collectAsStateWithLifecycle(true)
    val gate: MenuChangeGate = koinInject()
    val pages = vodMenuPages(
        VodMenuFacts(
            film = ui.film,
            trailer = ui.trailerKey != null,
            continueCard = callbacks.continueCard,
            downloads = downloads,
            canMove = callbacks.inList && ui.list.hasOwnOrder,
            enrich = ui.enrich,
        ),
    )
    val run = vodRowClicks(ui, railItems, calls, callbacks)
    val actions = pages.all().associateWith { row ->
        val (label, icon) = row.look(ui)
        PanelAction(
            key = row.name,
            label = stringResource(label),
            icon = icon,
            iconFilled = row == VodMenuRow.FAVORITE && ui.favourite,
            danger = row == VodMenuRow.HIDE,
            onClick = gate.guarding(row.changeKey) { callbacks.dismiss(); run(row) },
        )
    }
    MonoOptionsPanel(title = ui.title, pages = pages.withActions(actions), onDismiss = callbacks.dismiss)
}

@Composable
private fun vodRowClicks(ui: VodOptionsUi, railItems: List<LiveRailItem>, calls: VodOptionsCalls, callbacks: MonoMenuCallbacks): (VodMenuRow) -> Unit {
    val refetching = stringResource(R.string.content_refetching_tmdb)
    val hidden = rememberHiddenNote(callbacks.toast)
    return { row ->
        when (row) {
            VodMenuRow.DETAILS -> callbacks.openDetails()
            VodMenuRow.FAVORITE -> calls.onFavorite()
            VodMenuRow.WATCHED -> calls.onWatched()
            VodMenuRow.TRAILER -> ui.trailerKey?.let { callbacks.playTrailer(ui.title, it) }
            VodMenuRow.REMOVE_HISTORY -> calls.onRemoveHistory()
            VodMenuRow.DOWNLOAD -> calls.onDownload()
            VodMenuRow.CHANGE_PLACE -> calls.onChangePlace()
            VodMenuRow.MOVE_TO_CATEGORY ->
                callbacks.moveToCategory(originKey(ui.list, calls.folderKey), railItems.firstOrNull { it.key == ui.list }?.title)
            VodMenuRow.REFETCH -> { callbacks.toast.show(refetching); calls.onRefetch() }
            VodMenuRow.SET_NAME -> callbacks.setTmdbName()
            VodMenuRow.HIDE -> { calls.onHide(); hidden() }
            // They open the rows joined under them.
            VodMenuRow.MOVE, VodMenuRow.FIX_INFO -> Unit
        }
    }
}

private fun originKey(list: LiveKey, folderKey: (Long) -> String?): String? = when (list) {
    is LiveKey.Folder -> folderKey(list.id)
    is LiveKey.Custom -> list.id
    LiveKey.Favorites -> ContentOrderEntity.FAV_CONTEXT
    else -> null
}

private fun VodMenuRow.look(ui: VodOptionsUi): Pair<Int, OwnTVIcon> = when (this) {
    VodMenuRow.DETAILS -> R.string.details_more_details to OwnTVIcon.INFO
    VodMenuRow.FAVORITE -> (if (ui.favourite) R.string.content_remove_favourite else R.string.content_add_favourite) to OwnTVIcon.FAVORITE
    VodMenuRow.WATCHED -> (if (ui.watched) R.string.content_mark_unwatched else R.string.content_mark_watched) to OwnTVIcon.CHECK
    VodMenuRow.TRAILER -> R.string.content_play_trailer to OwnTVIcon.PLAY_CIRCLE
    VodMenuRow.REMOVE_HISTORY -> R.string.content_remove_history to OwnTVIcon.HISTORY
    VodMenuRow.DOWNLOAD -> (if (ui.film) R.string.content_download else R.string.content_download_all_episodes) to OwnTVIcon.DOWNLOADS
    VodMenuRow.MOVE -> R.string.content_move to OwnTVIcon.MOVE
    VodMenuRow.CHANGE_PLACE -> (if (ui.film) R.string.content_reorder_movie else R.string.content_reorder_series) to OwnTVIcon.MOVE
    VodMenuRow.MOVE_TO_CATEGORY -> R.string.content_move_to_category to OwnTVIcon.FOLDER
    VodMenuRow.FIX_INFO -> R.string.content_fix_info to OwnTVIcon.SPARKLE
    VodMenuRow.REFETCH -> R.string.content_refetch_tmdb to OwnTVIcon.REFRESH
    VodMenuRow.SET_NAME -> R.string.content_set_tmdb_name to OwnTVIcon.PENCIL
    VodMenuRow.HIDE -> R.string.common_hide to OwnTVIcon.EYE_OFF
}
