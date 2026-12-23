package tv.own.owntv.features.live.mono

import android.app.Application
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.database.dao.LiveRowDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveHomeRow
import tv.own.owntv.core.live.LiveHomeRows
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.ui.components.mono.FocusableCard
import tv.own.owntv.ui.components.mono.StartAlignedBringIntoViewSpec
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** Up, Down and CH+/- on the Live page's Home take a row's first card, also when the row was scrolled far. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class LiveHomeEntryTest {
    @get:Rule val rule = createComposeRule()

    private val rows = List(4) { row -> LiveHomeRow(LiveKey.Folder(row + 1L), List(20) { ChannelEntity(id = row * 100L + it, sourceId = 1, name = "North $it", streamUrl = "") }) }
    private val home = LiveHome(noReader()).also { LiveHome::class.java.getDeclaredMethod("setRows", List::class.java).apply { isAccessible = true }.invoke(it, rows) }
    private val exits = LiveStateExits(above = { left++ }, start = {})
    private lateinit var focus: LiveHomeFocus
    private lateinit var input: InputModeManager
    private var at: Pair<Int, Int>? = null
    private var left = 0

    private fun noReader() = LiveHomeRows(
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(LiveRowDao::class.java)) { _, _, _ -> error("not read here") } as LiveRowDao,
    ) { error("not read here") }

    @OptIn(ExperimentalFoundationApi::class)
    private fun show(direction: LayoutDirection) {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                input = LocalInputModeManager.current
                val scope = rememberCoroutineScope()
                focus = remember { LiveHomeFocus(home, scope) }
                val measures = rememberHomeMeasures()
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    Box(Modifier.size(900.dp, 326.dp)) {
                        HomeRowList(focus.list, measures, 326.dp) {
                            items(rows.size) { row ->
                                val cards = focus.row(rows[row])
                                CompositionLocalProvider(LocalBringIntoViewSpec provides StartAlignedBringIntoViewSpec(96f, direction == LayoutDirection.Rtl)) {
                                    LazyRow(Modifier.height(measures.row), cards.state, PaddingValues(horizontal = 48.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                        items(20) { card ->
                                            FocusableCard({}, 176.dp, 112.dp, Modifier.focusRequester(cards.requester(card)).onFocusChanged {
                                                if (it.isFocused) { at = row to card; cards.focused(card, rows[row].channels[card]) }
                                            }) {}
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
        rule.runOnIdle { focus.toRow(0) }
        rule.waitForIdle()
    }

    private fun move(move: GridMove, times: Int = 1) = repeat(times) {
        rule.runOnIdle { focus.move(move, exits) }
        rule.waitForIdle()
    }

    private fun assertFirst(row: Int) {
        assertEquals(row to 0, at)
        assertEquals("row $row stands at its start", 0 to 0, focus.row(rows[row]).state.run { firstVisibleItemIndex to firstVisibleItemScrollOffset })
    }

    private fun check(direction: LayoutDirection) {
        show(direction)
        assertFirst(0)
        move(GridMove.END, 12)
        assertEquals(0 to 12, at)
        move(GridMove.DOWN)
        assertFirst(1)
        move(GridMove.END, 7)
        move(GridMove.UP)
        assertFirst(0)
        rule.runOnIdle { focus.toRow(1) }
        rule.waitForIdle()
        assertFirst(1)
        // Back from the player or a menu: the card that was left.
        move(GridMove.END, 7)
        assertEquals(HomePlace(1, 7), home.memory.place(rows))
        move(GridMove.UP)
        // Held: keys faster than a row is drawn.
        rule.runOnIdle { repeat(3) { focus.move(GridMove.DOWN, exits) } }
        rule.waitForIdle()
        assertFirst(3)
        rule.runOnIdle { repeat(4) { focus.move(GridMove.UP, exits) } }
        rule.waitForIdle()
        assertEquals("up from the first row", 1, left)
    }

    @Test fun english() = check(LayoutDirection.Ltr)
    @Test fun arabic() = check(LayoutDirection.Rtl)
}
