package tv.own.owntv.features.settings

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BackupRowTitlesTest {
    @Test
    @Config(qualifiers = "en")
    fun `backup row titles are all distinct in English`() {
        assertDistinctTitles()
    }

    @Test
    @Config(qualifiers = "ar")
    fun `backup row titles are all distinct in Arabic`() {
        val titles = assertDistinctTitles()
        assertTrue("Expected Arabic backup titles: $titles", titles.all { it.any { c -> c in '\u0600'..'\u06FF' } })
    }

    private fun assertDistinctTitles(): List<String> {
        val app = RuntimeEnvironment.getApplication()
        assertEquals(4, BACKUP_ROW_TITLES.size)
        val titles = BACKUP_ROW_TITLES.map { app.getString(it).trim() }
        assertTrue("Empty backup title: $titles", titles.all { it.isNotEmpty() })
        assertEquals("Duplicate backup titles: $titles", titles.size, titles.toSet().size)
        return titles
    }
}
