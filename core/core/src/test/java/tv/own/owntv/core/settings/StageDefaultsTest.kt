package tv.own.owntv.core.settings

import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.settings.SettingsRepository.Keys
import tv.own.owntv.core.theme.GlassConfig

/** The TV app's one-time Stage defaults. */
class StageDefaultsTest {

    @Test
    fun `an update gets the Stage glass and background`() {
        val prefs = mutablePreferencesOf(
            Keys.ACTIVE_PROFILE to 1L,
            Keys.GLASS_SCOPE to 0, Keys.GLASS_ALPHA to 80,
            Keys.BG_STYLE to "PICTURE", Keys.BG_LOOK to "DARK", Keys.BG_DIM to 70,
        )
        SettingsRepository.stageDefaults(prefs)
        assertEquals(GlassConfig.ON_BITS, prefs[Keys.GLASS_SCOPE])
        assertEquals(50, prefs[Keys.GLASS_ALPHA])
        assertEquals("STAGE", prefs[Keys.BG_STYLE])
        assertNull(prefs[Keys.BG_LOOK])
        assertNull(prefs[Keys.BG_DIM])
        assertTrue(prefs[Keys.STAGE_DEFAULTS_APPLIED] == true)
    }

    @Test
    fun `a fresh phone install starts on Stage with glass on at the given opacity`() {
        val prefs = mutablePreferencesOf()
        SettingsRepository.phoneStageDefaults(prefs, alphaPct = 51)
        assertEquals(GlassConfig.ON_BITS, prefs[Keys.GLASS_SCOPE])
        assertEquals(51, prefs[Keys.GLASS_ALPHA])
        assertEquals("STAGE", prefs[Keys.BG_STYLE])
    }

    @Test
    fun `an existing phone install keeps its own look`() {
        val withProfile = mutablePreferencesOf(Keys.ACTIVE_PROFILE to 1L)
        SettingsRepository.phoneStageDefaults(withProfile, alphaPct = 51)
        assertNull(withProfile[Keys.GLASS_SCOPE])
        val glassOff = mutablePreferencesOf(Keys.GLASS_SCOPE to 0)
        SettingsRepository.phoneStageDefaults(glassOff, alphaPct = 51)
        assertEquals(0, glassOff[Keys.GLASS_SCOPE])
        assertNull(glassOff[Keys.BG_STYLE])
    }
}
