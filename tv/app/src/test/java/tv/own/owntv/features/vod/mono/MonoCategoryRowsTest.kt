package tv.own.owntv.features.vod.mono

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.ui.components.mono.pageListAlpha
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults

/** The category picker's rows, as they are laid out. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-mdpi")
class MonoCategoryRowsTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show(count: Int, selected: Int) {
        val entries = List(count) { MonoPickerEntry(LiveRailItem(LiveKey.Folder(it + 1L)), "Category $it", count = 12) }
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                Box(Modifier.width(348.dp).height(400.dp)) {
                    MonoCategoryRows(
                        entries, entries[selected].item.key, rememberLazyListState(), { true }, {}, {}, Modifier.fillMaxWidth().testTag("list"),
                    ) { at -> Modifier.testTag("row$at") }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun top(tag: String) = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot().top.value
    private fun bottom(tag: String) = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot().bottom.value

    @Test
    fun `the chosen category is lit, and only that one`() {
        show(count = 4, selected = 1)
        val lit = (0..3).map { rule.onNodeWithTag("row$it").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == true }
        assertEquals(listOf(false, true, false, false), lit)
    }

    @Test
    fun `rows fade with the distance from the focus, but stay readable, and the chosen one not at all`() {
        assertEquals(listOf(1f, 0.75f, 0.5f, 0.5f), listOf(0, 1, 2, 9).map { pageListAlpha(it, chosen = false) })
        assertEquals(1f, pageListAlpha(9, chosen = true))
        assertEquals("the focus is elsewhere", 1f, pageListAlpha(null, chosen = false))
    }

    @Test
    fun `a short list has no room for arrows`() {
        show(count = 4, selected = 0)
        assertEquals(top("list"), top("row0"), 0.5f)
        assertEquals(bottom("list"), bottom("row3"), 0.5f)
    }

    @Test
    fun `a long list keeps the room of the arrows`() {
        show(count = 40, selected = 0)
        assertTrue(top("row0") - top("list") >= MonoSidePanelDefaults.ArrowRoom.value)
        assertTrue(bottom("list") <= 400.5f)
    }
}
