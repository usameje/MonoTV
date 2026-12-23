package tv.own.owntv.player

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.core.live.ChannelDisplayName
import tv.own.owntv.features.live.mono.PreviewNote
import tv.own.owntv.features.shell.mono.TvPage
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** The card of the full-screen failure as drawn on a 1080p TV: 45% to 60% of the screen, in its middle. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class LiveFailureCardWidthTest {
    @get:Rule val rule = createComposeRule()

    private data class Case(val zoom: Int, val font: Float, val note: PreviewNote, val channel: String?, val logo: String?)

    private var case by mutableStateOf(Case(100, 1f, PreviewNote.NO_ANSWER, null, null))
    private val button = FocusRequester()

    private fun show(direction: LayoutDirection) = rule.setContent {
        MonoTheme(MonoFormFactor.TV) {
            CompositionLocalProvider(LocalLayoutDirection provides direction, LocalDensity provides Density(2f * TvPage.scale(case.zoom), case.font)) {
                Box(Modifier.fillMaxSize().testTag("screen")) {
                    key(case) {
                        LiveFailureMessage(
                            LiveFailure(case.note, null), FailedChannel(case.channel?.let { ChannelDisplayName(it) }, case.logo),
                            zapKeys = emptyList(), buttonFocus = button, onRetry = {}, onClose = {},
                        )
                    }
                }
            }
        }
    }

    /** The card's left and right edge: where the row a little under its top gets lighter than the page. */
    private fun edges(): Pair<Int, Int> {
        val picture = rule.onNodeWithTag("screen").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        fun light(x: Int, y: Int) = (picture.getPixel(x, y) shr 8) and 255
        val middle = picture.width / 2
        val top = (0 until picture.height).first { y -> light(middle, y) - light(2, y) > 8 }
        val row = top + 30
        val inside = (0 until picture.width).filter { light(it, row) - light(2, row) > 4 }
        return inside.first() to inside.last() + 1
    }

    private fun checkAll(direction: LayoutDirection, long: String) {
        show(direction)
        for (zoom in listOf(50, 100, 150)) for (font in listOf(1f, 1.4f)) for (note in listOf(PreviewNote.NO_ANSWER, PreviewNote.NOT_SENT)) {
            for ((name, logo) in listOf(null to null, "North" to null, long to "file:///none.png")) {
                case = Case(zoom, font, note, name, logo)
                rule.waitForIdle()
                val (left, right) = edges()
                val share = (right - left) / 1920f
                assertTrue("$case: $share", share in 0.449f..0.601f)
                assertEquals("$case: in the middle", 960f, (left + right) / 2f, 1.5f)
            }
        }
    }

    @Test
    fun english() = checkAll(LayoutDirection.Ltr, "A channel with a very long name ".repeat(6))

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi")
    fun arabic() = checkAll(LayoutDirection.Rtl, "قناة باسم طويل جدا ".repeat(8))
}
