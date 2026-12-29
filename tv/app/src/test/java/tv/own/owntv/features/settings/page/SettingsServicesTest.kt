package tv.own.owntv.features.settings.page

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.R
import tv.own.owntv.core.health.ServiceFinding
import tv.own.owntv.core.health.ServiceFix
import tv.own.owntv.core.health.ServiceKind
import tv.own.owntv.core.health.ServiceReport
import tv.own.owntv.core.health.ServiceState
import tv.own.owntv.core.health.inOrder

/** The lines of the service check: what they say, and what OK does on each. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SettingsServicesTest {
    @get:Rule val rule = createComposeRule()

    private val done = mutableListOf<String>()
    private val actions = ServiceActions(run = { done += "check" }, fix = { fix, report -> done += "$fix ${report.key}" })

    private fun rows(ui: ServicesUi, open: () -> Unit = {}): List<SettingsRow> {
        var rows = emptyList<SettingsRow>()
        rule.setContent { rows = serviceRows(ui, actions, open) }
        rule.waitForIdle()
        return rows
    }

    private val found = listOf(
        ServiceReport(ServiceKind.INTERNET, ServiceFinding.WORKS),
        ServiceReport(ServiceKind.PLAYLIST, ServiceFinding.PLAYLIST_ENDED, sourceId = 7, name = "Mine"),
        ServiceReport(ServiceKind.GUIDE, ServiceFinding.GUIDE_OLD, guides = listOf(3), days = 5),
        ServiceReport(ServiceKind.SUBTITLES, ServiceFinding.NO_SUBTITLE_ACCOUNT),
        ServiceReport(ServiceKind.TRAILERS, ServiceFinding.WORKS),
    ).inOrder()

    @Test
    fun `problems come first, then what is not set up, and the rest is one line`() {
        val rows = rows(ServicesUi(found))
        assertEquals(listOf("Mine", "TV guide", "OpenSubtitles account", "Other services"), rows.map { it.title })
        assertEquals(listOf(ServiceState.PROBLEM, ServiceState.PROBLEM, ServiceState.NOT_SET_UP, ServiceState.WORKS), rows.map { it.status })
        assertEquals("Problem: subscription ended", rows[0].value)
        assertEquals("Problem: not updated for 5 days", rows[1].value)
        assertEquals("Not set up", rows[2].value)
        assertEquals("Working: 2", rows[3].value)
        assertTrue(rows[3].help, "Internet" in rows[3].help && "Trailers" in rows[3].help)
    }

    /** Nothing in the app helps when the fault is the provider's, so the line must not promise a repair. */
    @Test
    fun `OK repairs what the app can repair, and only asks again otherwise`() {
        val rows = rows(ServicesUi(found)) { done += "open" }
        rows.forEach { it.onClick() }
        assertEquals(
            listOf("check", "${ServiceFix.REFRESH_GUIDE} ${rows[1].key}", "${ServiceFix.SUBTITLE_ACCOUNT} ${rows[2].key}", "open"),
            done,
        )
        assertEquals(R.string.settings_key_open, rows[3].okHint)
        assertFalse(rows[0].okHint == rows[1].okHint)
    }

    @Test
    fun `an update of the guide is not started twice`() {
        val guide = rows(ServicesUi(found, updatingGuide = true))[1]
        assertEquals("Updating…", guide.value)
        guide.onClick()
        assertEquals(emptyList<String>(), done)
    }

    @Test
    fun `the first check says so, without a colour`() {
        val row = rows(ServicesUi(running = true)).single()
        assertEquals("Checking…", row.value)
        assertNull(row.status)
    }

    @Test
    fun `a second check keeps the answers it has not asked for again`() {
        val again = listOf(ServiceReport(ServiceKind.PLAYLIST, ServiceFinding.WORKS, sourceId = 7, name = "Mine"))
        val shown = again.over(found)
        assertEquals(found.size, shown.size)
        assertEquals(ServiceFinding.WORKS, shown.single { it.kind == ServiceKind.PLAYLIST }.finding)
        assertEquals(ServiceFinding.GUIDE_OLD, shown.single { it.kind == ServiceKind.GUIDE }.finding)
    }
}
