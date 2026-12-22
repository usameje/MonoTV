package tv.own.owntv.core.settings

import android.content.Context
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.metadata.TestContext
import tv.own.owntv.core.metadata.emptySharedPreferences
import tv.own.owntv.core.settings.SettingsRepository.Keys
import tv.own.owntv.core.settings.SettingsRepository.SettingsImportResult
import tv.own.owntv.core.theme.AccentColor

/** Both apps are dark only: what an older version stored or backed up about Dark / Light / System means nothing. */
class RemovedThemeModeTest {
    private lateinit var dir: File
    private lateinit var context: Context

    @Before fun setUp() {
        dir = Files.createTempDirectory("removed-theme-test").toFile()
        context = TestContext(dir)
    }

    @After fun tearDown() {
        dir.deleteRecursively()
    }

    private fun repository() = SettingsRepository(context, LocaleStore(emptySharedPreferences(), null))

    @Test fun `an old backup restores, its theme mode is ignored`() = runTest {
        val settings = repository()
        // LIGHT and SYSTEM as an older version wrote them, a value nobody knows, and one of the wrong type.
        for (old in listOf<Any>("LIGHT", "SYSTEM", "SEPIA", 7)) {
            val backup = JSONObject().put("theme_mode", old).put(Keys.ACCENT.name, "AMBER").put("mono_theme", "rose")
            assertEquals(SettingsImportResult(), settings.importSettings(backup))
            assertEquals(AccentColor.AMBER, settings.accent.first())
            assertEquals("rose", settings.monoTheme.first())
        }
        assertFalse(settings.exportSettings().has("theme_mode"))
    }

    @Test fun `a pin of the removed row is dropped, the others stay in order`() = runTest {
        val settings = repository()
        settings.setQuickPinnedKeys(listOf("accent", "theme", "ui_zoom"))
        assertEquals(listOf("accent", "ui_zoom"), settings.quickPinnedKeys.first())
        settings.setQuickPinnedKeys(emptyList())
    }

    @Test fun `no setting reads the old key`() {
        val names = Keys::class.java.declaredFields
            .filter { androidx.datastore.preferences.core.Preferences.Key::class.java.isAssignableFrom(it.type) }
            .map { it.isAccessible = true; (it.get(Keys) as androidx.datastore.preferences.core.Preferences.Key<*>).name }
        assertFalse("theme_mode" in names)
    }
}
