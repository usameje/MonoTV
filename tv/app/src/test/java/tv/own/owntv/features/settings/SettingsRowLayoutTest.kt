package tv.own.owntv.features.settings

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import tv.own.owntv.core.health.ServiceFinding
import tv.own.owntv.core.health.ServiceKind
import tv.own.owntv.core.health.ServiceReport
import tv.own.owntv.core.health.inOrder
import tv.own.owntv.features.settings.page.BadgeTone
import tv.own.owntv.features.settings.page.LocalSettingsInner
import tv.own.owntv.features.settings.page.ServiceActions
import tv.own.owntv.features.settings.page.ServiceResults
import tv.own.owntv.features.settings.page.ServicesUi
import tv.own.owntv.features.settings.page.SettingsBadge
import tv.own.owntv.features.settings.page.SettingsInner
import tv.own.owntv.features.settings.page.SettingsPageState
import tv.own.owntv.features.settings.page.SettingsPlace
import tv.own.owntv.features.settings.page.SettingsRow
import tv.own.owntv.features.settings.page.SettingsRowItem
import tv.own.owntv.player.PlaybackErrorLog
import tv.own.owntv.player.PlayerFailureReason
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class SettingsRowLayoutTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `badge lies at the row end in LTR`() {
        showRow(LayoutDirection.Ltr)
        val row = rule.onNodeWithTag("row", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val title = rule.onNode(hasText("Title", substring = true), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val badge = rule.onNode(hasText("Default", substring = true), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("badge after title: title=$title badge=$badge", badge.left > title.right)
        assertTrue("badge inside row: row=$row badge=$badge", badge.right <= row.right)
        assertTrue("badge near row end: row=$row title=$title badge=$badge", row.right - badge.right < badge.left - title.right)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w1185dp-h667dp-xhdpi")
    fun `badge lies at the row end in RTL`() {
        showRow(LayoutDirection.Rtl)
        val row = rule.onNodeWithTag("row", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val title = rule.onNode(hasText("Title", substring = true), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val badge = rule.onNode(hasText("Default", substring = true), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("badge before title in RTL: title=$title badge=$badge", badge.right < title.left)
        assertTrue("badge inside row: row=$row badge=$badge", badge.left >= row.left)
        assertTrue("badge near row end in RTL: row=$row title=$title badge=$badge", badge.left - row.left < title.left - badge.right)
    }

    @Test
    fun `working service shows Works check without text and broken service shows its word`() {
        val reports = listOf(
            ServiceReport(ServiceKind.INTERNET, ServiceFinding.WORKS),
            ServiceReport(ServiceKind.PLAYLIST, ServiceFinding.PLAYLIST_REFUSED, sourceId = 1, name = "Mine"),
        ).inOrder()
        val state = SettingsPageState(place = SettingsPlace.FIX)
        show {
            Box(Modifier.fillMaxSize()) {
                val inner = remember { SettingsInner(state, SettingsPlace.entries, null, {}, {}) }
                CompositionLocalProvider(LocalSettingsInner provides inner) {
                    ServiceResults(ServicesUi(reports), state, ServiceActions({}, { _, _ -> }), onBack = {})
                }
            }
        }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        rule.onAllNodes(hasContentDescription("Works"), useUnmergedTree = true).assertCountEquals(1)
        rule.onAllNodes(hasText("Works", substring = true), useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodes(hasText("Problem", substring = true), useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun `error log entry shows arrow after badge`() {
        val entry = PlaybackErrorLog.Entry(
            atMs = 0L,
            engine = "exo",
            live = false,
            reason = PlayerFailureReason.HTTP_401,
            spec = null,
            raw = "http 401 raw detail",
            model = "TestModel",
            android = "Android 14",
        )
        show { Column(Modifier.width(520.dp)) { ErrorLogRows(listOf(entry)) } }
        val badge = rule.onNode(hasText("Error", substring = true), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val arrow = rule.onNodeWithTag("row_arrow", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("badge before arrow: badge=$badge arrow=$arrow", badge.right < arrow.left)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        rule.onNode(hasText("Provider rejected your login", substring = true) and hasClickAction())
            .performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        val openBadge = rule.onNode(hasText("Error", substring = true), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val openArrow = rule.onNodeWithTag("row_arrow", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("open badge before arrow: badge=$openBadge arrow=$openArrow", openBadge.right < openArrow.left)
    }

    private fun showRow(direction: LayoutDirection) {
        val row = SettingsRow(
            key = "sample",
            icon = OwnTVIcon.INFO,
            title = "Title",
            help = "",
            badge = SettingsBadge("Default", BadgeTone.ACCENT),
            onClick = {},
        )
        show(direction) {
            Box(Modifier.width(520.dp)) { SettingsRowItem(row, Modifier.testTag("row")) }
        }
    }

    private fun show(direction: LayoutDirection = LayoutDirection.Ltr, content: @Composable () -> Unit) {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                CompositionLocalProvider(LocalInputModeManager provides Keyboard, LocalLayoutDirection provides direction) {
                    content()
                }
            }
        }
        rule.waitForIdle()
    }

    private object Keyboard : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
}
