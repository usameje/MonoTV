package tv.own.owntv.features.customize

import androidx.paging.Pager
import androidx.paging.PagingDataEvent
import androidx.paging.PagingDataPresenter
import androidx.paging.PagingSource
import androidx.paging.PagingState
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomizeItemsPagingTest {

    /** A category of [TOTAL] rows, counted like Room counts them. */
    private class Numbers : PagingSource<Int, Int>() {
        override fun getRefreshKey(state: PagingState<Int, Int>): Int? = null
        override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Int> {
            val offset = params.key ?: 0
            val from = if (params is LoadParams.Prepend) (offset - params.loadSize).coerceAtLeast(0) else offset
            val to = if (params is LoadParams.Prepend) offset else (offset + params.loadSize).coerceAtMost(TOTAL)
            return LoadResult.Page(
                data = (from until to).toList(),
                prevKey = from.takeIf { it > 0 },
                nextKey = to.takeIf { it < TOTAL },
                itemsBefore = from,
                itemsAfter = TOTAL - to,
            )
        }
    }

    private class Rows(main: CoroutineContext) : PagingDataPresenter<Int>(main) {
        override suspend fun presentPagingDataEvent(event: PagingDataEvent<Int>) = Unit
    }

    @Test
    fun walkingTheWholeCategoryKeepsOnlyTheRowsAroundTheFocusedOne() = runBlocking {
        val rows = Rows(coroutineContext.minusKey(Job))
        val list = launch {
            Pager(CUSTOMIZE_ITEMS_PAGING) { Numbers() }.flow.collectLatest { rows.collectFrom(it) }
        }
        var most = 0
        withTimeout(60_000) {
            for (index in (0 until TOTAL step 20) + (TOTAL - 1 downTo 0 step 20)) {
                while (rows.size == 0) delay(1)
                while (rows[index] == null) delay(1)
                assertEquals(index, rows.peek(index))
                assertEquals("the list keeps its length", TOTAL, rows.size)
                most = maxOf(most, rows.snapshot().items.size)
            }
        }
        list.cancel()
        // One page may arrive before the farthest one goes.
        assertTrue("kept $most rows", most <= CUSTOMIZE_ITEMS_PAGING.maxSize + CUSTOMIZE_ITEMS_PAGING.pageSize)
    }

    @Test
    fun anOpenSpanKeepsTheRowsItPassed() {
        val key = { n: Int -> n.toString() }

        assertEquals((0..359).toList(), joinRows((0..299).toList(), (60..359).toList(), key))
        assertEquals((0..359).toList(), joinRows((60..359).toList(), (0..299).toList(), key))
        assertEquals((0..359).toList(), joinRows((0..359).toList(), (120..240).toList(), key))
        assertEquals((0..359).toList(), joinRows((120..240).toList(), (0..359).toList(), key))
        assertEquals((500..600).toList(), joinRows((0..100).toList(), (500..600).toList(), key))
        assertEquals((0..9).toList(), joinRows(emptyList(), (0..9).toList(), key))
    }

    private companion object {
        const val TOTAL = 3_000
    }
}
