package tv.own.owntv.features.library

import android.app.Application
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.rememberHeroLines
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** The words under Search's keyboard are as tall as [libraryInfoHeight] says, so the description is never cut at the screen's edge. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class LibraryInfoHeightTest {
    @get:Rule val rule = createComposeRule()

    private val full = HeroContent(
        title = "The Old Quarter", backdrop = null, year = "2025", rating = 9.0, ratingSource = RatingSource.IMDB,
        details = listOf("جريمة، دراما", "موسمان"), genresIndex = 0, ageRating = "18",
        description = "حكاية حي قديم تتغير فيه الحياة في ليلة واحدة، ويظهر سر عائلة منسي منذ سنوات طويلة. ".repeat(6),
    )

    private fun check(content: HeroContent) {
        var planned = 0f
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MonoTheme(MonoFormFactor.TV) {
                    planned = libraryInfoHeight(rememberHeroLines(), LINES, apart = content.linesApart)
                    LibraryInfo(content, LINES, Modifier.width(300.dp).testTag("info"), apart = content.linesApart)
                }
            }
        }
        val drawn = rule.onNodeWithTag("info").fetchSemanticsNode().size.height / rule.density.density
        assertEquals(planned, drawn, 2f)
    }

    @Test fun `with everything known`() = check(full)
    @Test fun `without a rating`() = check(full.copy(rating = null))
    @Test fun `without genres`() = check(full.copy(details = listOf("موسمان"), genresIndex = null))

    private companion object {
        const val LINES = 4
    }
}
