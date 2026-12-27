package tv.own.owntv.features.vod.mono

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The hub hero asks for a trailer key for every slide, and again when one settles later. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class HeroTrailerRequestsTest {
    @get:Rule val rule = createComposeRule()

    private val slides = listOf(1L, 2L, 3L)
    private val noted = mutableListOf<Long>()
    private var settled by mutableStateOf(emptySet<Long>())

    @Test
    fun `all slides are noted and noted again when one settles`() {
        rule.setContent {
            HeroTrailerRequests(slides, { it }, settled) { noted += it }
        }
        rule.mainClock.advanceTimeBy(MonoBrowseMetrics.HeroDebounceMs + 100)
        rule.waitForIdle()
        rule.runOnIdle { assertEquals(slides, noted) }

        rule.runOnIdle { settled = setOf(2L) }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(MonoBrowseMetrics.HeroDebounceMs + 100)
        rule.waitForIdle()
        rule.runOnIdle { assertEquals(slides + slides, noted) }
    }
}
