package tv.own.owntv.features.shell.host

import android.app.Application
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.components.mono.MonoToastHost
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** Work in the background: one start and one end per stretch, said one after another in the app's toast. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class BackgroundNewsTest {
    @get:Rule val rule = createComposeRule()

    private val toast = InAppToastState()
    private var video = false
    private var now = 0L
    private val queue = BackgroundNewsQueue(toast, { video }, { now })

    private fun open() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            LaunchedEffect(Unit) { queue.run() }
            MonoTheme(MonoFormFactor.TV) { MonoToastHost(toast) }
        }
        advance(200)
    }

    private fun advance(ms: Long) = repeat((ms / 100).toInt()) {
        now += 100
        rule.mainClock.advanceTimeBy(100, ignoreFrameDuration = true)
        rule.waitForIdle()
    }

    private fun shows(text: String) = rule.onNodeWithText(text, substring = true).assertExists()
    private fun add(job: String, text: String, kind: ToastKind = ToastKind.INFO, start: Boolean = false, overVideo: Boolean = false, unlessSaid: List<String> = emptyList()) =
        rule.runOnIdle { queue.add(BackgroundNews(job, text, kind, start, overVideo, unlessSaid)) }

    private fun stretches(script: suspend (MutableStateFlow<Set<String>>) -> Unit): List<String> = runBlocking {
        val running = MutableStateFlow(emptySet<String>())
        val log = mutableListOf<String>()
        val watch = launch { running.stretches(100, 200, { log += "start $it" }, { log += "end $it" }) }
        delay(20)
        script(running)
        delay(500)
        watch.cancel()
        log
    }

    @Test
    fun `a playlist is done only when its work in the background has ended too`() = runBlocking {
        val active = MutableStateFlow(mapOf(1L to "A"))
        val working = MutableStateFlow(setOf(1L, 2L))
        val seen = mutableListOf<List<Long>>()
        val watch = launch { syncingUntilDone(active, working).collect { all -> seen += all.map { it.first } } }
        // Waits for the result, not for a fixed time: a busy machine can take longer.
        suspend fun until(ids: List<Long>) = withTimeout(10_000) { while (seen.lastOrNull() != ids) delay(5) }
        until(listOf(1L))
        active.value = emptyMap()
        delay(100)
        assertEquals(listOf(1L), seen.last())
        // Another playlist's job, which has not begun to sync, holds nothing back.
        working.value = setOf(2L)
        until(emptyList())
        watch.cancel()
    }

    @Test
    fun `playlists that sync together or one after another share one start and one end`() {
        assertEquals(
            listOf("start [A, B]", "end [A, B, C]"),
            stretches {
                it.value = setOf("A")
                delay(30)
                it.value = setOf("A", "B")
                delay(150)
                it.value = emptySet()
                delay(50)
                it.value = setOf("C")
                delay(50)
                it.value = emptySet()
            },
        )
    }

    @Test
    fun `work that is over at once only says its end`() {
        assertEquals(listOf("end [A]"), stretches { it.value = setOf("A"); delay(20); it.value = emptySet() })
    }

    @Test
    fun `messages wait for the shown one and for each other`() {
        open()
        rule.runOnIdle { toast.show("Added to Favorites") }
        advance(300)
        add("sync", "Syncing A", start = true)
        add("imdb", "Updating ratings", start = true)
        advance(1_000)
        shows("Added to Favorites")
        advance(2_700)
        shows("Syncing A")
        advance(3_600)
        shows("Updating ratings")
    }

    @Test
    fun `a start that is still waiting is dropped once the end is known`() {
        open()
        add("other", "Other", start = true)
        advance(300)
        add("sync", "Syncing A", start = true)
        add("sync", "Sync complete", ToastKind.SUCCESS)
        advance(3_600)
        shows("Sync complete")
    }

    @Test
    fun `over a full-screen player only failures and recordings show`() {
        open()
        video = true
        add("sync", "Sync complete", ToastKind.SUCCESS)
        add("guide", "Guide failed", ToastKind.ERROR)
        add("rec", "Recording X", start = true, overVideo = true)
        advance(500)
        shows("Guide failed")
        advance(3_600)
        shows("Recording X")
        video = false
        advance(4_000)
        rule.onNodeWithText("Sync complete", substring = true).assertDoesNotExist()
    }

    @Test
    fun `what a key press already said is not said again`() {
        open()
        rule.runOnIdle { toast.show("Recording Channel 1") }
        advance(300)
        add("rec", "Recording The Film", start = true, unlessSaid = listOf("Recording Channel 1"))
        advance(4_000)
        rule.onNodeWithText("The Film", substring = true).assertDoesNotExist()
    }

    @Test
    fun `a long list of names is cut`() {
        assertEquals("A, B", shortList(listOf("A", "B", "A"), ", "))
        assertEquals("A, B +2", shortList(listOf("A", "B", "C", "D"), ", "))
    }
}
