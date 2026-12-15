package tv.own.owntv.core.settings

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataMode

class MetadataModeDefaultTest {

    @Test
    fun `fresh install defaults to TMDB_ONLY`() {
        assertEquals(MetadataMode.TMDB_ONLY, SettingsRepository.resolveMetadataMode(null, null))
    }

    @Test
    fun `legacy metadata_enabled maps false to PROVIDER and true to PROVIDER_PLUS_TMDB`() {
        assertEquals(MetadataMode.PROVIDER, SettingsRepository.resolveMetadataMode(null, false))
        assertEquals(MetadataMode.PROVIDER_PLUS_TMDB, SettingsRepository.resolveMetadataMode(null, true))
    }

    @Test
    fun `stored metadata_mode is preserved over legacy key and default`() {
        assertEquals(MetadataMode.PROVIDER, SettingsRepository.resolveMetadataMode("PROVIDER", true))
        assertEquals(MetadataMode.PROVIDER_PLUS_TMDB, SettingsRepository.resolveMetadataMode("PROVIDER_PLUS_TMDB", false))
        assertEquals(MetadataMode.TMDB_ONLY, SettingsRepository.resolveMetadataMode("TMDB_ONLY", false))
    }

    @Test
    fun `invalid stored metadata_mode falls back to legacy key or TMDB_ONLY`() {
        assertEquals(MetadataMode.TMDB_ONLY, SettingsRepository.resolveMetadataMode("UNKNOWN_MODE", null))
        assertEquals(MetadataMode.PROVIDER, SettingsRepository.resolveMetadataMode("UNKNOWN_MODE", false))
        assertEquals(MetadataMode.PROVIDER_PLUS_TMDB, SettingsRepository.resolveMetadataMode("UNKNOWN_MODE", true))
    }
}
