package tv.own.owntv.features.details.shared

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** The Related row asks for the facts its cards lack, without waiting for focus. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class DetailsRelatedRowTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `only cards without facts that are on screen are asked for`() {
        val asked = mutableListOf<Long>()
        val cards = (1L..16L).map {
            DetailsRelatedCard(it, "Title $it", null, null, null, RatingSource.TMDB, needsFacts = it != 2L)
        }
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) { DetailsRelatedRow(cards, {}, {}, null, {}, { asked += it }) }
        }
        rule.mainClock.advanceTimeBy(1_000)
        rule.runOnIdle {
            assertEquals(listOf(1L, 3L), asked.sorted().take(2))
            assertEquals(false, 16L in asked)
        }
    }
}
