package tv.own.owntv.ui.components

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeId

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class ProfilePortraitTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `every id from -1 to 29 draws without an exception, with and without a name`() {
        var name by mutableStateOf("Alex")
        val ids = (-1..29).toList()
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                Column(Modifier.testTag("grid")) {
                    ids.chunked(8).forEach { row ->
                        Row {
                            row.forEach { id ->
                                ProfilePortrait(avatarId = id, name = name, modifier = Modifier.size(32.dp))
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNode(hasText("A", substring = true), useUnmergedTree = true).assertExists()
        assertTrue(rule.onNodeWithTag("grid").captureToImage().width > 0)

        name = ""
        rule.waitForIdle()
        assertTrue(rule.onNodeWithTag("grid").captureToImage().width > 0)
    }

    @Test
    fun `older tiles draw as an accent circle with no fixed amber fill`() {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV, MonoThemeId.EMERALD) {
                Box(Modifier.testTag("tile").size(48.dp).background(Color.Black)) {
                    ProfilePortrait(avatarId = 0, name = "Alex", modifier = Modifier.size(48.dp))
                }
            }
        }
        rule.waitForIdle()
        val bmp = rule.onNodeWithTag("tile").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        val corner = Color(bmp.getPixel(0, 0))
        val disc = Color(bmp.getPixel(bmp.width / 4, bmp.height / 2))
        assertTrue("corner outside the circle stays black", corner.red < 0.05f && corner.green < 0.05f && corner.blue < 0.05f)
        assertTrue("id 0 disc uses the emerald accent rather than fixed amber", disc.green > disc.red + 0.1f)
    }
}
