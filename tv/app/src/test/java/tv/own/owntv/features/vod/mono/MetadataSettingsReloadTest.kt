package tv.own.owntv.features.vod.mono

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataConfig
import tv.own.owntv.core.metadata.MetadataMode

class MetadataSettingsReloadTest {
    private val scope = CoroutineScope(Job() + Dispatchers.Unconfined)
    private var reloads = 0
    private val config = MutableStateFlow(
        MetadataConfig(mode = MetadataMode.PROVIDER_PLUS_TMDB, language = "ar"),
    )

    @After fun stop() = scope.cancel()

    private fun watch() {
        MetadataSettingsReload(config, scope) { reloads++ }
    }

    @Test
    fun `initial config does not reload`() {
        watch()
        assertEquals(0, reloads)
    }

    @Test
    fun `language change reloads once`() {
        watch()
        config.value = config.value.copy(language = "en")
        assertEquals(1, reloads)
    }

    @Test
    fun `mode change reloads once`() {
        watch()
        config.value = config.value.copy(mode = MetadataMode.PROVIDER)
        assertEquals(1, reloads)
    }

    @Test
    fun `mode and language changed together reload once`() {
        watch()
        config.value = config.value.copy(mode = MetadataMode.TMDB_ONLY, language = "fr")
        assertEquals(1, reloads)
    }

    @Test
    fun `unrelated metadata config change does not reload`() {
        watch()
        config.value = config.value.copy(tmdbApiKey = "new-key")
        assertEquals(0, reloads)
    }

    @Test
    fun `repeated config reloads once only for a real change`() {
        val first = MetadataConfig(mode = MetadataMode.PROVIDER_PLUS_TMDB, language = "ar")
        val changed = first.copy(language = "en")
        MetadataSettingsReload(flowOf(first, first, changed, changed.copy(tmdbApiKey = "new-key")), scope) {
            reloads++
        }
        assertEquals(1, reloads)
    }

    @Test
    fun `each subsequent mode or language change reloads again`() {
        watch()
        config.value = config.value.copy(language = "en")
        config.value = config.value.copy(mode = MetadataMode.PROVIDER)
        assertEquals(2, reloads)
    }
}
