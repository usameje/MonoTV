package tv.own.owntv.features.live.mono

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.first
import tv.own.owntv.R
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.vod.mono.MonoPickerEntry
import tv.own.owntv.features.vod.mono.categoryRows
import tv.own.owntv.features.vod.mono.placeAfterChange
import tv.own.owntv.ui.components.mono.SideListFocus
import tv.own.owntv.ui.shared.format.westernDigits

/** The categories as the picker and the list beside the timetable show them. */
@Composable
internal fun rememberCategoryEntries(state: LivePageState, favourites: Boolean): List<MonoPickerEntry> {
    val items by state.liveVm.railItems.collectAsStateWithLifecycle()
    val counts by state.liveVm.railCounts.collectAsStateWithLifecycle()
    return liveListItems(items, favourites).map { item ->
        // Under the heading Favourites the single channels have a name of their own.
        val label = if (item.key == LiveKey.Favorites) CategoryLabel(stringResource(R.string.home_row_favorite_channels)) else monoCategoryLabel(item)
        MonoPickerEntry(item, label.name.westernDigits(), label.detail?.westernDigits(), counts[item.key])
    }
}

/** The focus of the category list beside the timetable. */
@Stable
internal class LiveCategoryFocus {
    val list = LazyListState()

    /** How many categories show; 0 until the list was measured. */
    var fit by mutableIntStateOf(0)
    private val rows = HashMap<LiveKey, FocusRequester>()

    /** Someone sends focus here: to [Asked.key], or to the category on show. */
    var asked by mutableStateOf<Asked?>(null)

    /** Focus is in the list. */
    var hasFocus = false

    /** The category focus was on last: its menu gives focus back to it. */
    var last: LiveKey? = null
        private set

    /** Its place then, for when it is gone. */
    private var lastAt = 0
    var shown: List<LiveKey> = emptyList()

    fun row(key: LiveKey): FocusRequester = rows.getOrPut(key) { FocusRequester() }

    fun request(key: LiveKey? = null) { asked = Asked(key) }

    fun focused(key: LiveKey, at: Int) {
        last = key
        lastAt = at
    }

    /** Brings the category at [at] to the middle, in one step and by whole rows. */
    fun show(at: Int) = list.requestScrollToItem(firstCategoryFor(at, fit.coerceAtLeast(1), shown.size))

    /** Where [key] stands in [keys], or what is now in its place. */
    fun placeOf(key: LiveKey, keys: List<LiveKey>): Int = keys.placeAfterChange(key, if (key == last) lastAt else 0)

    /** The category under the focus when it stands elsewhere in [keys] than before, or left. */
    fun displaced(keys: List<LiveKey>): LiveKey? = last?.takeIf { hasFocus && keys.getOrNull(lastAt) != it }

    /** One wish for focus; each is new, also for the same category. */
    class Asked(val key: LiveKey?)
}

/** What a key does in the category list; null leaves it to the list. */
internal enum class CategoryMove { PILLS, TIMETABLE, NOTHING }

/** Up from the first row leads to the pills, the end side to the timetable; the other two edges lead nowhere. */
internal fun categoryMove(row: Int, count: Int, move: GridMove): CategoryMove? = when (move) {
    GridMove.UP -> CategoryMove.PILLS.takeIf { row <= 0 }
    GridMove.DOWN -> CategoryMove.NOTHING.takeIf { row >= count - 1 }
    GridMove.START -> CategoryMove.NOTHING
    GridMove.END -> CategoryMove.TIMETABLE
}

/** The picker's own list on the timetable's lines, always open beside it. Walking it changes nothing; OK opens. */
@Composable
internal fun LiveCategoryList(state: LivePageState, modifier: Modifier) {
    val selectedKey by state.liveVm.selectedKey.collectAsStateWithLifecycle()
    val entries = rememberCategoryEntries(state, state.page.scope.favourites(selectedKey))
    val focus = state.categories
    val keys = remember(entries) { entries.map { it.item.key } }
    SideEffect { focus.shown = keys }
    AskedCategoryEffect(focus, keys, selectedKey)
    // Moved or gone with the focus on it. Asked before the new rows are drawn: one that is gone takes the focus with it.
    val displaced = remember(keys) { focus.displaced(keys) }
    LaunchedEffect(keys) { if (displaced != null && focus.asked == null && !state.overlay.hasAnyModal) focus.request(displaced) }
    // Before focus was in it, the list stands at the category on show.
    LaunchedEffect(selectedKey, keys.isEmpty()) {
        if (!focus.hasFocus && focus.asked == null && keys.isNotEmpty()) focus.arriveAt(keys.indexOf(selectedKey).coerceAtLeast(0))
    }
    val rowHeight = LiveGuideMetrics.rowHeight()
    val listFocus = remember { SideListFocus() }
    GuideCategoryRows(focus, modifier.onFocusChanged { focus.hasFocus = it.hasFocus }.categoryKeys(state).focusGroup()) {
        categoryRows(entries, selectedKey, { it.hasLiveMenu }, state::openBeside, state::categoryMenu, wrapText = false, listFocus) { at ->
            Modifier.height(rowHeight).guideCategory(focus, keys[at], at)
        }
    }
}

/** Answers [LiveCategoryFocus.asked] once the list is there: its row is scrolled into view and takes the focus. */
@Composable
internal fun AskedCategoryEffect(focus: LiveCategoryFocus, keys: List<LiveKey>, selectedKey: LiveKey) {
    LaunchedEffect(focus.asked, keys.isEmpty()) {
        val asked = focus.asked ?: return@LaunchedEffect
        if (keys.isEmpty()) return@LaunchedEffect
        val at = focus.placeOf(asked.key ?: selectedKey, keys)
        focus.arriveAt(at)
        // A row that moved with the focus on it does not tell again.
        if (runCatching { focus.row(keys[at]).requestFocus() }.getOrDefault(false)) focus.focused(keys[at], at)
        focus.asked = null
    }
}

/** A row of the list: it tells when focus comes to it, and the list then moves on with it. */
internal fun Modifier.guideCategory(focus: LiveCategoryFocus, key: LiveKey, at: Int): Modifier =
    focusRequester(focus.row(key)).onFocusChanged {
        if (it.hasFocus) {
            focus.focused(key, at)
            focus.show(at)
        }
    }

/** Waits for the list's first measure, then stands at the category at [at] and has its row drawn. */
internal suspend fun LiveCategoryFocus.arriveAt(at: Int) {
    snapshotFlow { fit }.first { it > 0 }
    val key = shown.getOrNull(at)?.toString() ?: return
    show(at)
    withFrameNanos { }
    snapshotFlow { list.layoutInfo.visibleItemsInfo.any { it.key == key } }.first { it }
}

@Composable
private fun Modifier.categoryKeys(state: LivePageState): Modifier {
    val layoutDirection = LocalLayoutDirection.current
    return onPreviewKeyEvent { e ->
        val focus = state.categories
        val move = e.key.gridMove(layoutDirection) ?: return@onPreviewKeyEvent false
        val action = categoryMove(focus.shown.indexOf(focus.last), focus.shown.size, move) ?: return@onPreviewKeyEvent false
        if (e.type == KeyEventType.KeyDown) when (action) {
            CategoryMove.PILLS -> state.toPill(state.pills.nearest(LiveGuideMetrics.categoryShare(state.paneWidth)))
            CategoryMove.TIMETABLE -> state.enterCards()
            CategoryMove.NOTHING -> Unit
        }
        true
    }
}

/** The arrow keys as ways through the page, in both writing directions. */
internal fun Key.gridMove(layoutDirection: LayoutDirection): GridMove? = when (this) {
    Key.DirectionUp -> GridMove.UP
    Key.DirectionDown -> GridMove.DOWN
    else -> when (horizontalDirection(layoutDirection)) {
        HorizontalDirection.START -> GridMove.START
        HorizontalDirection.END -> GridMove.END
        null -> null
    }
}
