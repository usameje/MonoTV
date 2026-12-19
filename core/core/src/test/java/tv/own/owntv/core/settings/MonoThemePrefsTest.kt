package tv.own.owntv.core.settings

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.settings.SettingsRepository.Keys
import tv.own.owntv.core.theme.MonoThemeSlug

class MonoThemePrefsTest {

    @Test
    fun `unset mono_theme defaults to midnight`() {
        assertEquals(MonoThemeSlug.DEFAULT, readMonoTheme(emptyPreferences()))
    }

    @Test
    fun `every built-in Mono theme slug round-trips`() {
        for (slug in MonoThemeSlug.ALL) {
            val prefs = mutablePreferencesOf()
            writeMonoTheme(prefs, slug)
            assertEquals(slug, readMonoTheme(prefs))
        }
    }

    @Test
    fun `unknown or blank mono_theme falls back to midnight`() {
        assertEquals(MonoThemeSlug.DEFAULT, readMonoTheme(mutablePreferencesOf(Keys.MONO_THEME to "")))
        assertEquals(MonoThemeSlug.DEFAULT, readMonoTheme(mutablePreferencesOf(Keys.MONO_THEME to "   ")))
        assertEquals(MonoThemeSlug.DEFAULT, readMonoTheme(mutablePreferencesOf(Keys.MONO_THEME to "ocean")))

        val prefs = mutablePreferencesOf()
        writeMonoTheme(prefs, "unknown")
        assertEquals(MonoThemeSlug.DEFAULT, readMonoTheme(prefs))
    }

    @Test
    fun `case and whitespace normalize cleanly`() {
        assertEquals(
            MonoThemeSlug.VIOLET,
            readMonoTheme(mutablePreferencesOf(Keys.MONO_THEME to "  ViOlEt  ")),
        )
        val prefs = mutablePreferencesOf()
        writeMonoTheme(prefs, " EMERALD ")
        assertEquals(MonoThemeSlug.EMERALD, prefs[Keys.MONO_THEME])
    }

    @Test
    fun `import validation rejects unknown themes and normalizes valid ones`() {
        assertNull(SettingsImportRules.string("mono_theme", "neon"))
        assertNull(SettingsImportRules.string("mono_theme", ""))
        assertEquals(MonoThemeSlug.AMBER, SettingsImportRules.string("mono_theme", " AMBER "))
        assertEquals(MonoThemeSlug.ROSE, SettingsImportRules.string("mono_theme", "rose"))
    }
}
