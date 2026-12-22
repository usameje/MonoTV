package tv.own.owntv.ui.shared.components

import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MonoProgressBarTest {
    @Test fun fillsFromTheStartEdge_exceptMediaTime() {
        assertFalse(fillsFromRight(LayoutDirection.Ltr, alwaysLtr = false))
        assertTrue(fillsFromRight(LayoutDirection.Rtl, alwaysLtr = false))
        assertFalse(fillsFromRight(LayoutDirection.Rtl, alwaysLtr = true))
        assertEquals(ProgressFill(0f, 25f), progressFill(0.25f, 100f, 4f, fromRight = false))
        assertEquals(ProgressFill(75f, 25f), progressFill(0.25f, 100f, 4f, fromRight = true))
    }

    @Test fun aVerySmallProgressShowsAPiece_andNoneShowsNone() {
        assertEquals(ProgressFill(0f, 8f), progressFill(0.001f, 100f, 4f, fromRight = false))
        assertEquals(ProgressFill(92f, 8f), progressFill(0.001f, 100f, 4f, fromRight = true))
        assertEquals(0f, progressFill(0f, 100f, 4f, fromRight = false).width)
        assertEquals(100f, progressFill(1.7f, 100f, 4f, fromRight = false).width)
    }
}
