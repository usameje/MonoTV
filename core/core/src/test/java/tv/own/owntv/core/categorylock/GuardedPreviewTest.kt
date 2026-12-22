package tv.own.owntv.core.categorylock

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The Live preview and category locks: nothing sealed starts, and what runs stops when it is sealed. */
class GuardedPreviewTest {

    private data class Channel(val id: Long, val categoryId: Long?)

    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val sealed = MutableStateFlow<Set<Long>>(emptySet())
    private val notForProfile = mutableSetOf<Long>()
    private val log = mutableListOf<String>()
    private var gate: CompletableDeferred<Unit>? = null
    private var tuned = false

    private val preview = GuardedPreview<Channel>(
        scope, sealed, { it.categoryId },
        mayPlay = {
            gate?.await()
            playbackAccess({ it.categoryId !in notForProfile }, { it.categoryId in sealed.value }) == PlaybackAccess.ALLOWED
        },
        start = { log += "start ${it.id}"; !tuned },
        stop = { log += "stop" },
    )

    private val news = Channel(1, categoryId = 10)
    private val film = Channel(2, categoryId = 20)

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun aLockedChannelNeverStarts() {
        sealed.value = setOf(10)
        preview.request(news)
        assertEquals(emptyList<String>(), log)
        assertNull(preview.shown.value)
    }

    @Test
    fun aChannelNotForTheProfileNeverStarts() {
        notForProfile += 10
        preview.request(news)
        assertEquals(emptyList<String>(), log)
    }

    @Test
    fun aRunningPreviewStopsWhenItsCategoryIsSealedAndTheRememberedChannelStaysOff() {
        preview.request(news)
        sealed.value = setOf(10)
        assertEquals(listOf("start 1", "stop"), log)
        // The app is back and the screen asks for the channel it remembers.
        preview.request(news)
        assertEquals(listOf("start 1", "stop"), log)
        // The PIN opened the category.
        sealed.value = emptySet()
        preview.request(news)
        assertEquals(listOf("start 1", "stop", "start 1"), log)
    }

    @Test
    fun sealingAnotherCategoryLeavesThePreviewAlone() {
        preview.request(film)
        sealed.value = setOf(10)
        assertEquals(listOf("start 2"), log)
    }

    @Test
    fun aCheckStillRunningStartsNothingOnceThePreviewEnded() {
        gate = CompletableDeferred()
        preview.request(news)
        preview.ended()
        gate!!.complete(Unit)
        assertEquals(emptyList<String>(), log)
    }

    @Test
    fun theLatestRequestWins() {
        gate = CompletableDeferred()
        preview.request(news)
        preview.request(film)
        gate!!.complete(Unit)
        assertEquals(listOf("start 2"), log)
    }

    @Test
    fun aPreviewThatDidNotTakeOverIsNotStoppedLater() {
        tuned = true
        preview.request(news)
        sealed.value = setOf(10)
        assertEquals(listOf("start 1"), log)
    }

    @Test
    fun aScreenDropsTheRememberedChannelWhileItsCategoryIsSealed() {
        val remembered = listOf(null, news, film)
        assertEquals(news, firstUnsealed(remembered, emptySet()) { it.categoryId })
        assertEquals(film, firstUnsealed(remembered, setOf(10L)) { it.categoryId })
        assertNull(firstUnsealed(remembered, setOf(10L, 20L)) { it.categoryId })
        assertEquals(Channel(3, null), firstUnsealed(listOf(Channel(3, null)), setOf(10L)) { it.categoryId })
    }
}
