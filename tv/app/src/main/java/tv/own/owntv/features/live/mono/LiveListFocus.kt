package tv.own.owntv.features.live.mono

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.features.live.CategoryListPort

/**
 * The category list's focus, for whoever sends focus there. Asking is always answered: the chosen category is
 * scrolled into view and focused once its row is placed, else the search field gets focus.
 */
@Stable
internal class LiveListFocus(val list: LazyListState) : CategoryListPort {
    val search = FocusRequester()
    private val rows = HashMap<Int, FocusRequester>()

    /** Counts the requests; the list answers each. */
    var asked by mutableIntStateOf(0)
        private set
    override var selectedRow: Int? = null

    /** Focus is in the list, its search field included. */
    var hasFocus = false

    /** The row Down from the tabs and CH+/- continue from. */
    var focusedRow by mutableIntStateOf(0)

    fun row(index: Int): FocusRequester = rows.getOrPut(index) { FocusRequester() }

    /** Sends focus to the chosen category. */
    fun request() { asked++ }

    fun onScreen(row: Int): Boolean = list.layoutInfo.visibleItemsInfo.any { it.index == row }

    override suspend fun show(row: Int): Boolean {
        focusedRow = row
        if (!onScreen(row)) list.scrollToItem(row)
        val placed = withTimeoutOrNull(PLACE_TIMEOUT_MS) {
            snapshotFlow { onScreen(row) }.first { it }
        }
        withFrameNanos { }
        return placed == true
    }

    override fun focusRow(row: Int): Boolean = runCatching { row(row).requestFocus() }.getOrDefault(false)
    override fun focusSearch(): Boolean = runCatching { search.requestFocus() }.getOrDefault(false)

    private companion object {
        const val PLACE_TIMEOUT_MS = 500L
    }
}
