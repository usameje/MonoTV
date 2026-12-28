package tv.own.owntv.features.live.mono

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.EqualName
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** Channel cards as drawn: logo and name stand at the same height on all of them, whatever else a card has to say. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class LiveCardPlacesTest {
    @get:Rule val rule = createComposeRule()
    @get:Rule val files = TemporaryFolder()

    private val programmes = mutableStateOf(emptyMap<Long, XtEpgEntry>())
    private val equal = mutableStateOf(emptyMap<Long, EqualName>())
    private val favourites = mutableStateOf(emptySet<Long>())
    private val clock = mutableStateOf(500L)
    private val programme = XtEpgEntry("Evening news", null, startMs = 0, stopMs = 1_000)

    private fun logo(): String = files.newFile().apply {
        val picture = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.Red.toArgb()) }
        outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }.toURI().toString()

    private fun show(vararg names: String, logo: String?) {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                val slot = LiveCardSlot(
                    LiveCardsFocus(rememberLazyGridState(), rememberCoroutineScope()), programmes, favourites, clock, {}, {},
                )
                CompositionLocalProvider(LocalEqualNames provides equal) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        names.forEachIndexed { at, name ->
                            Row(Modifier.testTag("card$at")) {
                                LiveChannelCard(slot, ChannelEntity(id = at.toLong(), sourceId = 1, name = name, logoUrl = logo, streamUrl = ""), at, 160.dp)
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun card(at: Int): Rect = rule.onNodeWithTag("card$at").fetchSemanticsNode().boundsInRoot

    private fun text(at: Int, text: String): Rect =
        rule.onNode(hasText(text, substring = true) and hasAnyAncestor(hasTestTag("card$at")), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    /** The first and the last row of the logo's red, in the middle of the card. */
    private fun logoRows(at: Int): Pair<Int, Int> {
        fun rows(): List<Int> {
            val picture = rule.onNodeWithTag("card$at").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
            return (0 until picture.height).filter { picture.getPixel(picture.width / 2, it) == Color.Red.toArgb() }
        }
        runCatching { rule.waitUntil(5_000) { rows().isNotEmpty() } }
        val rows = rows()
        assertTrue("the logo of $at is drawn", rows.isNotEmpty())
        return rows.first() to rows.last()
    }

    private fun aWord(id: Long) { equal.value += id to EqualName("HD", null, listOf(null)) }

    @Test
    fun logoAndNameStandAtOneHeight() {
        programmes.value = mapOf(1L to programme, 3L to programme)
        aWord(2); aWord(3)
        show("North 1", "East 2", LONG, "West 4", logo = logo())
        val names = listOf("North", "East", "channel", "West").mapIndexed { at, name -> text(at, name).top }
        assertEquals(names.toString(), 1, names.distinct().size)
        val logos = names.indices.map(::logoRows)
        assertEquals(logos.toString(), 1, logos.distinct().size)
        assertEquals("the programmes too", text(1, "Evening").top, text(3, "Evening").top, 0f)
        for (at in names.indices) assertEquals("the card keeps its size", 112f * 2, card(at).height, 0.5f)
    }

    @Test
    fun aGuideThatArrivesMovesNothing() {
        show(LONG, logo = logo())
        val name = text(0, "channel").top
        val logo = logoRows(0)
        programmes.value = mapOf(0L to programme)
        rule.waitForIdle()
        text(0, "Evening")
        assertEquals(name, text(0, "channel").top)
        assertEquals(logo, logoRows(0))
    }

    @Test
    fun aNameInTheLogosPlaceStaysToo() {
        aWord(0)
        show(LONG, "North 1", logo = null)
        val name = text(0, "channel")
        assertEquals(name.top, text(1, "North").top)
        assertTrue("under the marks", name.top - card(0).top >= (8 + 20) * 2)
        assertTrue("the word is inside the card", text(0, "HD").bottom <= card(0).bottom - 8)
        programmes.value = mapOf(0L to programme)
        rule.waitForIdle()
        assertEquals(name.top, text(0, "channel").top)
    }

    @Test
    fun theQualityWordStandsUnderTheNameInTheMiddle() {
        aWord(0)
        show(LONG, logo = logo())
        val name = text(0, "channel")
        val word = text(0, "HD")
        assertTrue("under it: $word, $name", word.top >= name.bottom - 1)
        assertTrue("inside the card", word.bottom <= card(0).bottom - 8)
        assertEquals("in the middle", card(0).center.x, word.center.x, 1f)
        assertEquals("the name keeps the card's middle", card(0).center.x, name.center.x, 1f)
        rule.onNode(hasText("·", substring = true), useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun withAProgrammeTheWordFollowsTheNameAndThePairIsCentred() {
        aWord(0)
        programmes.value = mapOf(0L to programme)
        show("North 1", logo = logo())
        val name = text(0, "North")
        val word = text(0, "HD")
        val dot = text(0, "·")
        assertTrue("right behind it, the dot between them", dot.left - name.right in 0f..10f && word.left - dot.right in 0f..10f)
        assertEquals("on its line", name.center.y, word.center.y, 6f)
        assertEquals("the pair in the middle", card(0).center.x, (name.left + word.right) / 2, 1.5f)
    }

    @Test
    fun aLargeFontMakesEveryLogoSmallerAlike() {
        val normal = cardPlaces(text = 48.dp, nameText = 62.dp, marks = 20.dp)
        assertEquals(32.dp, normal.logo)
        val large = cardPlaces(text = 70.dp, nameText = 90.dp, marks = 26.dp)
        assertTrue("${large.logo}", large.logo < 32.dp && large.logo > 0.dp)
        assertTrue(large.nameTop >= 8.dp + 26.dp)
    }

    private companion object {
        const val LONG = "A channel with a long name of its own"
    }
}
