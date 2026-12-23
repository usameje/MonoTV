package tv.own.owntv.ui.components.mono

import androidx.compose.runtime.Composable
import org.koin.compose.koinInject
import tv.own.owntv.core.model.ContentMenu
import tv.own.owntv.features.settings.lock.MenuChangeGate
import tv.own.owntv.ui.components.MenuAction
import tv.own.owntv.ui.components.arranged
import tv.own.owntv.ui.components.guardedBy

/** Always there when they apply, whatever the user's own menu order and hidden actions say. */
private val FIXED_KEYS = setOf("tmdb_details", "favourite", "remove_continue", "hide", "delete_subtitles")

/** The first page of a film or a series, and of its Continue watching card, which has no trailer row. */
private val FIRST_PAGE = listOf("tmdb_details", "favourite", "mark_watched", "play_trailer")
private val FIRST_PAGE_CONTINUE = listOf("tmdb_details", "favourite", "mark_watched", "remove_history", "remove_continue")

/** The actions the user's own order arranges ([arranged]); the others have their fixed place. */
internal fun arrangeable(actions: List<MenuAction>): List<MenuAction> = actions.filterNot { it.key in FIXED_KEYS }

/**
 * Which action is on which page. [arranged] is [arrangeable] in the user's order without the hidden ones; in the
 * [shippedOrder] the second page keeps the menu's groups. Hide is always last. A trailer or the subtitles that are not there
 * ([disabled]) have no row.
 */
internal fun vodPanelPages(
    actions: List<MenuAction>,
    arranged: List<MenuAction>,
    shippedOrder: Boolean,
    disabled: Set<String>,
    continueCard: Boolean,
): PanelPages<MenuAction> {
    val shown = (actions.filter { it.key in FIXED_KEYS } + arranged)
        .filterNot { it.key in disabled && (it.key in FIXED_KEYS || it.key == "play_trailer") }
    val first = (if (continueCard) FIRST_PAGE_CONTINUE else FIRST_PAGE).mapNotNull { key -> shown.firstOrNull { it.key == key } }
    val hide = shown.filter { it.key == "hide" }
    val subtitles = shown.filter { it.key == "delete_subtitles" }
    val rest = arranged.filter { it in shown && it !in first } + subtitles
    val groups = if (shippedOrder) rest.groupBy { it.group }.values.toList() else listOf(rest)
    return panelPages(first, groups + listOf(hide))
}

/** Hold-OK options of a movie or series, in the one two-page panel. */
@Composable
fun MonoVodSidePanel(
    title: String,
    menu: ContentMenu,
    actions: List<MenuAction>,
    disabled: Set<String>,
    onDismiss: () -> Unit,
    /** Held on a Continue watching card: removing it from there stands where the trailer is elsewhere. */
    continueCard: Boolean = false,
) {
    val own = arranged(menu, arrangeable(actions))
    // [arranged] guards its own; the fixed ones are guarded here.
    val gate: MenuChangeGate = koinInject()
    val pages = vodPanelPages(actions.map { it.guardedBy(gate) }, own.actions, own.headings, disabled, continueCard)
    MonoOptionsPanel(
        title = title,
        pages = pages.map { PanelAction(it.key, it.label, it.icon, enabled = it.key !in disabled, onClick = it.onClick) },
        onDismiss = onDismiss,
    )
}
