package tv.own.owntv.features.vod.mono

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.ui.components.mono.HERO_FOCUS_REST_MS
import tv.own.owntv.ui.components.mono.RestedTitle

/** When a focused title's details are read and asked for, on a clock the test moves by hand. */
class FocusedDetailsTest {
    private class Clock {
        private var now = 0L
        private val due = mutableListOf<Pair<Long, CompletableDeferred<Unit>>>()

        suspend fun wait(ms: Long) = CompletableDeferred<Unit>().also { due += now + ms to it }.await()

        fun pass(ms: Long) {
            val end = now + ms
            while (true) {
                val next = due.filter { it.first <= end }.minByOrNull { it.first } ?: break
                due -= next
                now = next.first
                next.second.complete(Unit)
            }
            now = end
        }
    }

    private val scope = CoroutineScope(Job() + Dispatchers.Unconfined)
    private val clock = Clock()
    private var released = CompletableDeferred(Unit)
    private val stored = mutableMapOf<Long, MetadataCacheEntity>()
    private val reads = mutableListOf<Long>()
    private val requests = mutableListOf<Long>()
    private var answer: suspend (Long) -> MetadataCacheEntity? = { row(it) }

    private val facts = MonoVodFacts<Long>(
        scope, { it },
        stored = { reads += it; stored[it] },
        fetch = { requests += it; answer(it) },
        lookup = FocusedLookup(clock::wait) { released.await() },
    ) { _, _ -> }

    @After fun stop() = scope.cancel()

    private fun row(id: Long, votes: Int? = 10) = MetadataCacheEntity(
        key = "movie:$id", tmdbId = id.toInt(), imdbId = null, type = "movie", title = "T$id", year = null, overview = null,
        posterPath = null, backdropPath = null, rating = null, genresJson = null, castJson = null, trailerKey = null,
        logoPath = null, originalLanguage = null, updatedAt = 1L, voteCount = votes,
    )

    @Test fun `a stored title is there before the hero turns to it, without a request`() {
        stored[1] = row(1)
        facts.requestFocused(1)
        clock.pass(HERO_FOCUS_REST_MS - 1)
        assertEquals("T1", facts.facts.value[1]?.title)
        clock.pass(5_000)
        assertTrue(requests.isEmpty())
        // Focused again: known, so not even read.
        facts.requestFocused(1)
        clock.pass(5_000)
        assertEquals(listOf(1L), reads)
    }

    @Test fun `an unseen title is asked for after the full wait, once`() {
        facts.requestFocused(2)
        clock.pass(699)
        assertTrue(requests.isEmpty())
        clock.pass(1)
        assertEquals(listOf(2L), requests)
        assertEquals("T2", facts.facts.value[2]?.title)
        facts.requestFocused(2)
        clock.pass(5_000)
        assertEquals(listOf(2L), requests)
    }

    @Test fun `a stored title without its later facts shows at once and is completed after the full wait`() {
        stored[3] = row(3, votes = null)
        facts.requestFocused(3)
        clock.pass(HERO_FOCUS_REST_MS)
        assertNull(facts.facts.value.getValue(3).voteCount)
        assertTrue(requests.isEmpty())
        clock.pass(400)
        assertEquals(listOf(3L), requests)
        assertEquals(10, facts.facts.value.getValue(3).voteCount)
    }

    @Test fun `scrolling past cards reads nothing and asks nothing`() {
        (1L..50L).forEach { facts.requestFocused(it); clock.pass(100) }
        assertTrue(reads.isEmpty())
        assertTrue(requests.isEmpty())
        clock.pass(700)
        assertEquals(listOf(50L), requests)
    }

    @Test fun `a held key reads nothing however slow the steps are`() {
        released = CompletableDeferred()
        (1L..20L).forEach { facts.requestFocused(it); clock.pass(900) }
        assertTrue(reads.isEmpty())
        assertTrue(requests.isEmpty())
        released.complete(Unit)
        clock.pass(700)
        assertEquals(listOf(20L), reads)
        assertEquals(listOf(20L), requests)
    }

    @Test fun `a late answer stays with its own title`() {
        val late = CompletableDeferred<MetadataCacheEntity?>()
        answer = { if (it == 1L) late.await() else row(it) }
        facts.requestFocused(1)
        clock.pass(700)
        facts.requestFocused(2)
        clock.pass(200)
        late.complete(row(1))
        assertEquals("T1", facts.facts.value[1]?.title)
        assertFalse(2L in facts.facts.value)
    }

    @Test fun `details that arrive do not start the hero's rest again`() {
        val hero = RestedTitle<String>(firstAtOnce = true, wait = clock::wait)
        focus(hero, "A")
        assertEquals("A", hero.shown("A", "A"))
        val b = focus(hero, "B")
        assertEquals("A", hero.shown("B", "B"))
        clock.pass(200)
        assertEquals("A", hero.shown("B", "B with details"))
        clock.pass(100)
        assertEquals("B with details", hero.shown("B", "B with details"))
        // Later news about the title on show: at once.
        assertEquals("B with more", hero.shown("B", "B with more"))
        b.cancel()
        // Moving on: news about B no longer counts, and C waits its own rest.
        focus(hero, "C")
        assertEquals("B with more", hero.shown("C", "C"))
    }

    @Test fun `a hub row entered from the hero rests on its first card too`() {
        val hero = RestedTitle<String>(firstAtOnce = false, wait = clock::wait)
        focus(hero, "A")
        assertNull(hero.shown("A", "A"))
        clock.pass(HERO_FOCUS_REST_MS)
        assertEquals("A", hero.shown("A", "A"))
        focus(hero, null)
        assertNull(hero.shown(null, null))
    }

    private fun focus(hero: RestedTitle<String>, key: String?) = scope.launch { hero.rest(key) }

    @Test fun `a key counts as held from its first repeat until its release`() {
        fun waiting() = scope.launch { HeldKey.released() }
        HeldKey.onKey(down = true, repeatCount = 0)
        assertTrue(waiting().isCompleted)
        HeldKey.onKey(down = true, repeatCount = 1)
        val held = waiting()
        HeldKey.onKey(down = true, repeatCount = 2)
        assertFalse(held.isCompleted)
        HeldKey.onKey(down = false, repeatCount = 0)
        assertTrue(held.isCompleted)
        // A page or panel opens, or the app loses focus: no release will be seen.
        HeldKey.onKey(down = true, repeatCount = 5)
        val stuck = waiting()
        assertFalse(stuck.isCompleted)
        HeldKey.reset()
        assertTrue(stuck.isCompleted)
    }

    @Test fun `settled marks found, missing and failed lookups and drops stale ones after clear`() {
        val inFlight = CompletableDeferred<MetadataCacheEntity?>()
        answer = { id ->
            when (id) {
                1L -> row(1)
                2L -> null
                3L -> throw IllegalStateException("offline")
                4L -> inFlight.await()
                else -> row(id)
            }
        }
        facts.request(1)
        facts.request(2)
        facts.request(3)
        assertTrue(1L in facts.settled.value)
        assertTrue(2L in facts.settled.value)
        assertTrue(3L in facts.settled.value)

        facts.request(4)
        assertFalse(4L in facts.settled.value)
        facts.clear()
        assertTrue(facts.settled.value.isEmpty())

        inFlight.complete(row(4))
        assertFalse(4L in facts.facts.value)
        assertFalse(4L in facts.settled.value)
    }
}
