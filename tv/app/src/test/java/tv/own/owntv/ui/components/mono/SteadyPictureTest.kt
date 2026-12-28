package tv.own.owntv.ui.components.mono

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil3.ColorImage
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.IOException

private data class Poster(val color: Color, val arrives: CompletableDeferred<Boolean> = CompletableDeferred())

/** A card whose picture is replaced by a better one is never empty in between. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class SteadyPictureTest {
    @get:Rule val rule = createComposeRule()

    private val provider = Poster(Color.Red)
    private val better = Poster(Color.Green)
    private var shown by mutableStateOf(provider)
    private var errors = 0

    @Before
    fun loader() {
        val fetchers = Fetcher.Factory<Poster> { poster, _, _ ->
            Fetcher {
                if (!poster.arrives.await()) throw IOException()
                ImageFetchResult(ColorImage(poster.color.toArgb(), 20, 20), isSampled = false, dataSource = DataSource.MEMORY)
            }
        }
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(ApplicationProvider.getApplicationContext<Application>())
                .components { add(fetchers) }
                .coroutineContext(Dispatchers.Main.immediate)
                .build(),
        )
    }

    @After
    fun reset() = SingletonImageLoader.reset()

    private fun show() = rule.setContent {
        Box(Modifier.size(20.dp).background(Color.Black).testTag("card")) { SteadyPicture("A film", shown) { errors++ } }
    }

    private fun assertDrawn(color: Color) {
        rule.waitForIdle()
        assertEquals(color, rule.onNodeWithTag("card").captureToImage().toPixelMap()[10, 10])
    }

    @Test
    fun `the old picture stays until the better one is there`() {
        show()
        assertDrawn(Color.Black)
        provider.arrives.complete(true)
        assertDrawn(Color.Red)
        rule.runOnIdle { shown = better }
        assertDrawn(Color.Red)
        better.arrives.complete(true)
        assertDrawn(Color.Green)
    }

    @Test
    fun `a better one that fails leaves the old one`() {
        show()
        provider.arrives.complete(true)
        assertDrawn(Color.Red)
        rule.runOnIdle { shown = better }
        better.arrives.complete(false)
        assertDrawn(Color.Red)
        assertEquals(1, errors)
        rule.runOnIdle { shown = provider }
        assertDrawn(Color.Red)
    }
}
