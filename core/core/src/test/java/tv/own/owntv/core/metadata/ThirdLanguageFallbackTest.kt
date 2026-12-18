package tv.own.owntv.core.metadata

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThirdLanguageFallbackTest {

    @Test
    fun `non-English search falls back to en-US when localized hits fail TitleMatchScorer`() = runBlocking {
        val calls = mutableListOf<String?>()
        val outcome = MetadataRepository.resolveSearchMatch(
            query = "Anatomy of a Fall",
            year = 2023,
            isOverride = false,
            lang = "ar",
        ) { _, langOverride ->
            calls += langOverride
            when (langOverride) {
                null -> listOf(
                    MetadataSearchResult(
                        tmdbId = 915935,
                        type = MetadataType.MOVIE,
                        title = "تشريح سقوط",
                        originalTitle = "Anatomie d'une chute",
                        year = 2023,
                        overview = null,
                        posterPath = null,
                        popularity = 50.0,
                    ),
                )
                "en-US" -> listOf(
                    MetadataSearchResult(
                        tmdbId = 915935,
                        type = MetadataType.MOVIE,
                        title = "Anatomy of a Fall",
                        originalTitle = "Anatomie d'une chute",
                        year = 2023,
                        overview = "A woman is suspected of her husband's murder.",
                        posterPath = "/poster.jpg",
                        popularity = 50.0,
                    ),
                )
                else -> emptyList()
            }
        }

        assertEquals(listOf(null, "en-US"), calls)
        val resolved = outcome as MetadataRepository.SearchOutcome.Resolved
        assertEquals(915935, resolved.best?.result?.tmdbId)
    }

    @Test
    fun `English or blank language does not perform a redundant fallback search`() = runBlocking {
        for (lang in listOf("", "en", "en-US", "en-GB")) {
            val calls = mutableListOf<String?>()
            val outcome = MetadataRepository.resolveSearchMatch(
                query = "Nonexistent Film",
                year = 2024,
                isOverride = false,
                lang = lang,
            ) { _, langOverride ->
                calls += langOverride
                emptyList()
            }
            assertEquals("lang=$lang", listOf<String?>(null), calls)
            val resolved = outcome as MetadataRepository.SearchOutcome.Resolved
            assertNull(resolved.best)
        }
    }

    @Test
    fun `transport failure on en-US fallback returns TransportFailure so nothing is negative-cached`() = runBlocking {
        val outcome = MetadataRepository.resolveSearchMatch(
            query = "Anatomy of a Fall",
            year = 2023,
            isOverride = false,
            lang = "ar",
        ) { _, langOverride ->
            when (langOverride) {
                null -> emptyList()
                else -> null
            }
        }
        assertTrue(outcome is MetadataRepository.SearchOutcome.TransportFailure)
    }

    @Test
    fun `buildSearchUrl uses languageOverride when provided`() {
        val url = TmdbProvider.buildSearchUrl(
            baseUrl = "https://worker.example.com",
            apiKey = null,
            language = "en-US",
            type = MetadataType.MOVIE,
            query = "Anatomy of a Fall",
            year = 2023,
            includeAdult = false,
        )
        assertTrue(url.startsWith("https://worker.example.com/3/search/movie?"))
        assertTrue(url.contains("language=en-US"))
        assertFalse(url.contains("api_key="))
    }
}
