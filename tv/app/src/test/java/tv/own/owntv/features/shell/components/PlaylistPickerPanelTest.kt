package tv.own.owntv.features.shell.components

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class PlaylistPickerPanelTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `the current playlist is marked and another is chosen once`() {
        val chosen = mutableListOf<Long>()
        var closed = 0
        val lists = listOf(1L to "One", 2L to "Two").map { (id, name) -> SourceEntity(id = id, name = name, type = SourceType.XTREAM, url = "") }
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                PlaylistPickerPanel(lists, mapOf(1L to 1707, 2L to 5), activeId = 1L, onSelect = { chosen += it }, onResync = {}, onDismiss = { closed++ })
            }
        }
        rule.waitForIdle()
        rule.onNode(hasText("1,707", substring = true) and hasClickAction()).assertIsSelected()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        rule.onNode(hasText("Two", substring = true) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(listOf(2L), chosen)
        assertEquals(1, closed)
    }
}
