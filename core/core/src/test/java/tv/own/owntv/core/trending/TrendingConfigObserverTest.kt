package tv.own.owntv.core.trending

import java.util.concurrent.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataConfig
import tv.own.owntv.core.metadata.MetadataMode

@OptIn(ExperimentalCoroutinesApi::class)
class TrendingConfigObserverTest {

    @Test
    fun `first emission at startup is ignored even when enabled`() = runTest {
        val configs = MutableSharedFlow<MetadataConfig>(extraBufferCapacity = 4)
        var triggers = 0
        val job = launch {
            TrendingConfigObserver.observeTriggers(configs, debounceMs = 2_000L) { triggers++ }
        }
        advanceUntilIdle()

        configs.emit(MetadataConfig(mode = MetadataMode.TMDB_ONLY, tmdbApiKey = "secret-key-123", builtInKey = ""))
        advanceTimeBy(5_000L)
        advanceUntilIdle()

        assertEquals(0, triggers)
        job.cancel()
    }

    @Test
    fun `enabled false to true triggers once`() = runTest {
        val configs = MutableSharedFlow<MetadataConfig>(extraBufferCapacity = 4)
        val triggered = mutableListOf<TrendingConfigObserver.TriggerState>()
        val job = launch {
            TrendingConfigObserver.observeTriggers(configs, debounceMs = 2_000L) { triggered += it }
        }
        advanceUntilIdle()

        configs.emit(MetadataConfig(mode = MetadataMode.TMDB_ONLY, tmdbApiKey = "", builtInKey = ""))
        advanceUntilIdle()
        configs.emit(MetadataConfig(mode = MetadataMode.TMDB_ONLY, tmdbApiKey = "my-own-key", builtInKey = ""))
        advanceTimeBy(2_100L)
        advanceUntilIdle()

        assertEquals(1, triggered.size)
        assertEquals(MetadataConfig.Tier.OWN_KEY, triggered.single().tier)
        job.cancel()
    }

    @Test
    fun `unchanged config and mode-only swap do not trigger`() = runTest {
        val configs = MutableSharedFlow<MetadataConfig>(extraBufferCapacity = 8)
        var triggers = 0
        val job = launch {
            TrendingConfigObserver.observeTriggers(configs, debounceMs = 2_000L) { triggers++ }
        }
        advanceUntilIdle()

        val initial = MetadataConfig(mode = MetadataMode.PROVIDER_PLUS_TMDB, tmdbApiKey = "key-abc", builtInKey = "")
        configs.emit(initial)
        advanceUntilIdle()

        // Same config again
        configs.emit(initial)
        // Mode change between two enabled modes with identical key/tier
        configs.emit(initial.copy(mode = MetadataMode.TMDB_ONLY))
        // Whitespace-only difference in key
        configs.emit(initial.copy(mode = MetadataMode.TMDB_ONLY, tmdbApiKey = "  key-abc  "))
        advanceTimeBy(5_000L)
        advanceUntilIdle()

        assertEquals(0, triggers)
        job.cancel()
    }

    @Test
    fun `key change while enabled triggers`() = runTest {
        val configs = MutableSharedFlow<MetadataConfig>(extraBufferCapacity = 8)
        val triggered = mutableListOf<MetadataConfig.Tier>()
        val job = launch {
            TrendingConfigObserver.observeTriggers(configs, debounceMs = 2_000L) { triggered += it.tier }
        }
        advanceUntilIdle()

        configs.emit(MetadataConfig(mode = MetadataMode.TMDB_ONLY, tmdbApiKey = "key-1", builtInKey = ""))
        advanceUntilIdle()

        configs.emit(MetadataConfig(mode = MetadataMode.TMDB_ONLY, tmdbApiKey = "key-2", builtInKey = ""))
        advanceTimeBy(2_100L)
        advanceUntilIdle()

        configs.emit(MetadataConfig(mode = MetadataMode.TMDB_ONLY, tmdbApiKey = "key-3", builtInKey = ""))
        advanceTimeBy(2_100L)
        advanceUntilIdle()

        assertEquals(listOf(MetadataConfig.Tier.OWN_KEY, MetadataConfig.Tier.OWN_KEY), triggered)
        job.cancel()
    }

    @Test
    fun `enabled true to false does not trigger, re-enabling triggers again`() = runTest {
        val configs = MutableSharedFlow<MetadataConfig>(extraBufferCapacity = 8)
        var triggers = 0
        val job = launch {
            TrendingConfigObserver.observeTriggers(configs, debounceMs = 2_000L) { triggers++ }
        }
        advanceUntilIdle()

        val enabledCfg = MetadataConfig(mode = MetadataMode.TMDB_ONLY, tmdbApiKey = "key-1", builtInKey = "")
        configs.emit(enabledCfg)
        advanceUntilIdle()

        configs.emit(enabledCfg.copy(tmdbApiKey = ""))
        advanceTimeBy(3_000L)
        advanceUntilIdle()
        assertEquals(0, triggers)

        configs.emit(enabledCfg)
        advanceTimeBy(2_100L)
        advanceUntilIdle()
        assertEquals(1, triggers)
        job.cancel()
    }

    @Test
    fun `rapid double writes collapse into one debounced trigger`() = runTest {
        val configs = MutableSharedFlow<MetadataConfig>(extraBufferCapacity = 8)
        var triggers = 0
        val job = launch {
            TrendingConfigObserver.observeTriggers(configs, debounceMs = 2_000L) { triggers++ }
        }
        advanceUntilIdle()

        configs.emit(MetadataConfig(mode = MetadataMode.TMDB_ONLY, tmdbApiKey = "", builtInKey = ""))
        advanceUntilIdle()

        configs.emit(MetadataConfig(mode = MetadataMode.TMDB_ONLY, tmdbApiKey = "key-1", builtInKey = ""))
        advanceTimeBy(500L)
        configs.emit(MetadataConfig(mode = MetadataMode.TMDB_ONLY, tmdbApiKey = "key-2", builtInKey = ""))
        advanceTimeBy(2_100L)
        advanceUntilIdle()

        assertEquals(1, triggers)
        job.cancel()
    }

    @Test
    fun `fingerprint hashes key without leaking the raw key`() {
        val rawKey = "super_secret_tmdb_api_key_98765"
        val a = TrendingConfigObserver.triggerStateOf(
            MetadataConfig(mode = MetadataMode.TMDB_ONLY, tmdbApiKey = rawKey, builtInKey = ""),
        )
        val b = TrendingConfigObserver.triggerStateOf(
            MetadataConfig(mode = MetadataMode.TMDB_ONLY, tmdbApiKey = rawKey + "_2", builtInKey = ""),
        )
        assertFalse(a.fingerprint.contains(rawKey))
        assertFalse(b.fingerprint.contains(rawKey))
        assertNotEquals(a.fingerprint, b.fingerprint)
        assertTrue(a.fingerprint.length == 64)
    }

    @Test
    fun `enqueueSequentially waits for first then enqueues remaining, even on failure or timeout`() = runTest {
        val order = mutableListOf<Long>()
        TrendingConfigObserver.enqueueSequentially(
            sourceIds = listOf(10L, 20L, 30L),
            enqueue = { order += it },
            awaitFirstFinished = { id ->
                assertEquals(10L, id)
                delay(100L)
            },
            firstWaitTimeoutMs = 5_000L,
        )
        assertEquals(listOf(10L, 20L, 30L), order)

        val orderAfterTimeout = mutableListOf<Long>()
        TrendingConfigObserver.enqueueSequentially(
            sourceIds = listOf(1L, 2L),
            enqueue = { orderAfterTimeout += it },
            awaitFirstFinished = { delay(60_000L) },
            firstWaitTimeoutMs = 1_000L,
        )
        assertEquals(listOf(1L, 2L), orderAfterTimeout)

        val orderAfterFailure = mutableListOf<Long>()
        TrendingConfigObserver.enqueueSequentially(
            sourceIds = listOf(5L, 6L),
            enqueue = { orderAfterFailure += it },
            awaitFirstFinished = { throw IllegalStateException("work manager error") },
            firstWaitTimeoutMs = 5_000L,
        )
        assertEquals(listOf(5L, 6L), orderAfterFailure)
    }

    @Test
    fun `enqueueSequentially rethrows CancellationException`() = runTest {
        var threw = false
        try {
            TrendingConfigObserver.enqueueSequentially(
                sourceIds = listOf(1L, 2L),
                enqueue = {},
                awaitFirstFinished = { throw CancellationException("cancelled") },
                firstWaitTimeoutMs = 5_000L,
            )
        } catch (_: CancellationException) {
            threw = true
        }
        assertTrue(threw)
    }
}
