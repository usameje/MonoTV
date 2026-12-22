package tv.own.owntv.ui.shared.components

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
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

/** The bar as drawn on a light picture: the accent untouched, the picture through the empty part. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi")
class MonoProgressBarPixelsTest {
    @get:Rule val rule = createComposeRule()

    private val picture = Color(0xFF80A0C0)
    private val colors = MonoPalettes.of(MonoThemeId.EMERALD, true)
    private val empty = colors.progressTrackOnPicture.compositeOver(picture)

    @Test fun filledIsTheExactAccent_andTheRestLetsThePictureThrough() {
        val bar = draw(progress = 0.5f)
        bar.assertPixel(0.25f, colors.accent)
        bar.assertPixel(0.75f, empty)
    }

    @Test fun inArabicItFillsFromTheRight() {
        val bar = draw(progress = 0.25f, rtl = true)
        bar.assertPixel(0.9f, colors.accent)
        bar.assertPixel(0.5f, empty)
    }

    @Test fun theBufferedLineShowsInsideTheEmptyPart() {
        val bar = draw(progress = 0.25f, buffered = 0.6f)
        bar.assertPixel(0.4f, colors.accent)
        bar.assertPixel(0.4f, empty, y = 0.15f)
        bar.assertPixel(0.8f, empty)
    }

    @Test fun aFullBarIsAllAccent() {
        val bar = draw(progress = 1f)
        for (x in listOf(0.05f, 0.5f, 0.95f)) bar.assertPixel(x, colors.accent)
    }

    @Test fun aLightTheme_onADarkScrim_usesTheDarkAccent_bufferedLineToo() {
        val bar = draw(progress = 0.25f, buffered = 0.6f, dark = false)
        bar.assertPixel(0.1f, colors.accent)
        bar.assertPixel(0.4f, colors.accent)
        bar.assertPixel(0.8f, empty)
    }

    @Test fun aLightTheme_onAWash_usesItsOwnAccentAndTheTextColour() {
        val light = MonoPalettes.of(MonoThemeId.EMERALD, false)
        val bar = draw(progress = 0.5f, dark = false, behind = BarBackground.Page)
        bar.assertPixel(0.25f, light.accent)
        bar.assertPixel(0.75f, light.progressTrack.compositeOver(picture))
    }

    private fun draw(
        progress: Float,
        buffered: Float = 0f,
        rtl: Boolean = false,
        dark: Boolean = true,
        behind: BarBackground = BarBackground.Dark,
    ): Bitmap {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                MonoTheme(MonoFormFactor.TV, MonoThemeId.EMERALD, darkTheme = dark) {
                    Box(Modifier.testTag("bar").width(200.dp).background(picture)) {
                        MonoProgressBar(progress, Modifier.fillMaxWidth(), 8.dp, buffered = buffered, behind = behind)
                    }
                }
            }
        }
        return rule.onNodeWithTag("bar").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
    }

    private fun Bitmap.assertPixel(x: Float, wanted: Color, y: Float = 0.5f) {
        val got = Color(getPixel((width * x).toInt(), (height * y).toInt()))
        val off = maxOf(abs(got.red - wanted.red), abs(got.green - wanted.green), abs(got.blue - wanted.blue))
        assertTrue("at $x: ${got.toArgb().toUInt().toString(16)}, wanted ${wanted.toArgb().toUInt().toString(16)}", off < 0.02f)
    }
}
