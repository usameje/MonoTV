package tv.own.owntv.ui.components.mono

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.R
import tv.own.owntv.core.theme.UiFontScale
import tv.own.owntv.features.shell.mono.TvPage
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** `See all` on the narrowest card there is, a home poster: its words are whole at every font size. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class SeeAllLabelTest {
    @get:Rule val rule = createComposeRule()

    private var font by mutableStateOf(UiFontScale.DEFAULT)
    private var label = ""

    /** [own] or, without it, the app's words. */
    private fun check(own: String? = null) {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                CompositionLocalProvider(LocalDensity provides Density(2f * TvPage.scale(100), UiFontScale.factor(font))) {
                    label = own ?: stringResource(R.string.home_see_all)
                    key(font) {
                        SeeAllCard(SeeAll(label, CardSizes.homePosterWidth, CardSizes.homePosterHeight, onClick = {}, count = 12345), Modifier)
                    }
                }
            }
        }
        for (size in UiFontScale.MIN..UiFontScale.MAX step UiFontScale.STEP) {
            font = size
            rule.waitForIdle()
            val got = mutableListOf<TextLayoutResult>()
            rule.onNodeWithText(label, substring = true, useUnmergedTree = true).fetchSemanticsNode()
                .config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(got)
            val text = got.single()
            assertFalse("font $size: cut", (0 until text.lineCount).any(text::isLineEllipsized) || text.hasVisualOverflow)
        }
    }

    @Test fun english() = check()

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi")
    fun arabic() = check()

    @Test fun aLongerLanguageTakesASecondLine() = check("Alles anzeigen")
}
