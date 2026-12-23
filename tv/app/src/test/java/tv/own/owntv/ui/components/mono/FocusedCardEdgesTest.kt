package tv.own.owntv.ui.components.mono

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeId
import kotlin.math.abs

/** The focused first and last card of a row, as drawn: border and growth go past the list's own edges, in both directions. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class FocusedCardEdgesTest {
    @get:Rule val rule = createComposeRule()

    private val colors = MonoPalettes.of(MonoThemeId.EMERALD)
    private val focus = List(CARDS) { FocusRequester() }

    private lateinit var input: InputModeManager

    // Live, Movies and Series.
    @Test fun liveGridInEnglish() = bothEndsAreDrawn(LayoutDirection.Ltr) { Grid(Peek(20.dp, 40.dp)) }
    @Test fun liveGridInArabic() = bothEndsAreDrawn(LayoutDirection.Rtl) { Grid(Peek(20.dp, 40.dp)) }
    @Test fun filmGridInEnglish() = bothEndsAreDrawn(LayoutDirection.Ltr) { Grid(peek = null) }
    @Test fun filmGridInArabic() = bothEndsAreDrawn(LayoutDirection.Rtl) { Grid(peek = null) }

    // Home and the hubs.
    @Test fun pageOfRowsInEnglish() = bothEndsAreDrawn(LayoutDirection.Ltr) { Rows() }
    @Test fun pageOfRowsInArabic() = bothEndsAreDrawn(LayoutDirection.Rtl) { Rows() }

    @Composable
    private fun Grid(peek: Peek?) {
        val state = rememberLazyGridState()
        LazyVerticalGrid(
            GridCells.Fixed(COLUMNS), state = state, contentPadding = PaddingValues(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(GAP.dp), verticalArrangement = Arrangement.spacedBy(GAP.dp),
            modifier = Modifier.size(WIDTH.dp, 200.dp).softGridEdges(state, colors.background, clearTop = 4.dp, peek = peek) { 0 },
        ) { items(CARDS) { Card(it) } }
    }

    @Composable
    private fun Rows() {
        val state = rememberLazyListState()
        LazyColumn(
            state = state, contentPadding = PaddingValues(top = 12.dp),
            modifier = Modifier.size(WIDTH.dp, 200.dp).softRowsEnd({ state.layoutInfo }, colors.background) { true },
        ) {
            items(2) { row -> Row(horizontalArrangement = Arrangement.spacedBy(GAP.dp)) { repeat(COLUMNS) { Card(row * COLUMNS + it) } } }
        }
    }

    @Composable
    private fun Card(index: Int) = FocusableCard({}, CARD.dp, 100.dp, Modifier.focusRequester(focus[index])) {}

    private fun bothEndsAreDrawn(direction: LayoutDirection, list: @Composable () -> Unit) {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV, MonoThemeId.EMERALD) {
                input = LocalInputModeManager.current
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    Box(Modifier.testTag("page").size((WIDTH + 2 * SIDE).dp, 260.dp).background(colors.background).absolutePadding(left = SIDE.dp, right = SIDE.dp)) { list() }
                }
            }
        }
        // A key was pressed last, as on a TV: only then a card can take the focus.
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
        val ltr = direction == LayoutDirection.Ltr
        val left = if (ltr) 0 else COLUMNS - 1
        focusOn(left).run { assertTrue("left edge of the card on the left", accentBetween(SIDE - 5f, SIDE - 1.5f)) }
        focusOn(COLUMNS - 1 - left).run { assertTrue("right edge of the card on the right", accentBetween(SIDE + WIDTH + 1.5f, SIDE + WIDTH + 5f)) }
    }

    private fun focusOn(index: Int): Bitmap {
        rule.runOnIdle { focus[index].requestFocus() }
        rule.waitForIdle()
        return rule.onNodeWithTag("page").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
    }

    /** Whether the border's colour is there between two places, in dp, in the middle of the first row. */
    private fun Bitmap.accentBetween(from: Float, to: Float): Boolean {
        val dp = width / (WIDTH + 2f * SIDE)
        return ((from * dp).toInt()..(to * dp).toInt()).any { x ->
            val got = Color(getPixel(x, (62 * dp).toInt()))
            maxOf(abs(got.red - colors.accent.red), abs(got.green - colors.accent.green), abs(got.blue - colors.accent.blue)) < 0.05f
        }
    }

    private companion object {
        const val COLUMNS = 3
        const val CARDS = 6
        const val CARD = 120
        const val GAP = 16
        const val WIDTH = COLUMNS * CARD + (COLUMNS - 1) * GAP
        const val SIDE = 40
    }
}
