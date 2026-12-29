package tv.own.owntv.features.customize

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import tv.own.owntv.ui.shared.components.MonoListRhythm
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val NEIGHBOURS = 2

/** The part of the list around what moves: [names] in order, and which of them move. */
internal data class MoveWindow(val names: List<String>, val moving: Set<Int>)

/** What moves, with up to two neighbours on either side; the middle of a long block is left out. */
internal fun <T> moveWindow(rows: List<T>, moves: (T) -> Boolean, name: (T) -> String): MoveWindow? {
    val first = rows.indexOfFirst(moves)
    if (first < 0) return null
    val last = rows.indexOfLast(moves)
    val shown = ((first - NEIGHBOURS)..(first + 1)) + ((last - 1)..(last + NEIGHBOURS))
    val places = shown.distinct().sorted().filter { it in rows.indices }
    return MoveWindow(places.map { name(rows[it]) }, places.indices.filter { moves(rows[places[it]]) }.toSet())
}

/** Where a category or an item stands in its list while it moves: the page with the list is covered then. */
@Composable
internal fun MovePlace(window: MoveWindow) {
    val colors = MonoThemeTokens.colors
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(MonoListRhythm.RowGap)) {
        window.names.forEachIndexed { index, name ->
            val moves = index in window.moving
            MonoText(
                name,
                style = MonoThemeTokens.typography.label,
                color = if (moves) colors.onBackground else colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (moves) Modifier.background(colors.surface, MonoThemeTokens.shapes.medium) else Modifier)
                    .padding(horizontal = MonoSidePanelDefaults.SettledRowInset, vertical = MonoListRhythm.RowPadding),
            )
        }
    }
}
