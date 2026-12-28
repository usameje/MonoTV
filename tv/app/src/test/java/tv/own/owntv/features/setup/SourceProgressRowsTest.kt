package tv.own.owntv.features.setup

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.sync.ImportStage
import tv.own.owntv.core.sync.SyncPhase

class SourceProgressRowsTest {
    private val all = ImportStage(liveActive = true, moviesActive = true, seriesActive = true)

    @Test
    fun `there are no rows before the first item or while connections are measured`() {
        assertEquals(emptyList<SourceProgressRow>(), sourceProgressRows(all))
        assertEquals(emptyList<SourceProgressRow>(), sourceProgressRows(all.copy(liveProcessed = 5, measuringStream = 1, measuringOf = 3)))
    }

    @Test
    fun `each kind waits, works, then is done`() {
        val stage = all.copy(liveProcessed = 900, moviesProcessed = 40, finished = setOf(SyncPhase.LIVE))
        assertEquals(
            listOf(
                SourceProgressRow(SyncPhase.LIVE, 900, RowMark.DONE),
                SourceProgressRow(SyncPhase.MOVIES, 40, RowMark.WORKING),
                SourceProgressRow(SyncPhase.SERIES, 0, RowMark.WAITING),
            ),
            sourceProgressRows(stage),
        )
    }

    @Test
    fun `a kind that is not fetched has no row, and an empty one can be done`() {
        val stage = ImportStage(moviesActive = true, seriesActive = true, finished = setOf(SyncPhase.SERIES))
        assertEquals(
            listOf(SourceProgressRow(SyncPhase.MOVIES, 0, RowMark.WAITING), SourceProgressRow(SyncPhase.SERIES, 0, RowMark.DONE)),
            sourceProgressRows(stage),
        )
    }
}
