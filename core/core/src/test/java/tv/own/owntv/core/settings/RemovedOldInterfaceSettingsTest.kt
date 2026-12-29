package tv.own.owntv.core.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.metadata.TestContext
import tv.own.owntv.core.metadata.emptySharedPreferences
import tv.own.owntv.core.settings.SettingsRepository.Keys
import tv.own.owntv.core.settings.SettingsRepository.SettingsImportResult
import tv.own.owntv.core.theme.AccentColor

/**
 * The old TV interface and the weather are gone, and their settings with them: what an older version stored or backed up
 * about them is skipped, and everything else in the same backup still restores.
 */
class RemovedOldInterfaceSettingsTest {
    private lateinit var dir: File
    private lateinit var context: Context

    /** One value per removed setting, as the older versions wrote them. */
    private val removed = mapOf<String, Any>(
        "use_new_ui" to false,
        "vod_layout" to "SEPARATE", "live_layout" to "SEPARATE",
        "nav_style" to "FLOATING", "nav_size" to "WIDE", "nav_length" to "FULL", "nav_widen" to "OFF",
        "nav_hide_after_ms" to 3000,
        "clock_time_color" to "ACCENT", "clock_date_color" to "#112233", "clock_weather_color" to "",
        "guide_preview_on_ok" to false,
        "panel_w_live_on" to true, "panel_w_live_cat" to 40, "panel_w_live_list" to 60, "panel_w_live_preview" to 0,
        "panel_w_movies_on" to true, "panel_w_movies_cat" to 20, "panel_w_series_on" to true,
        "live_stage_sheet" to 30, "live_stage_list" to 100, "live_stage_preview" to 0,
        "cinematic_details_movies" to 50, "cinematic_sheet_series" to 30,
        "guide_width_on" to true, "guide_width_channels" to 30, "guide_width_epg" to 70,
        "last_guide_category" to "FAVORITES",
        "weather_enabled" to true, "weather_location" to "Somewhere", "weather_auto_location" to true, "weather_fahrenheit" to true,
    )

    @Before fun setUp() {
        dir = Files.createTempDirectory("removed-old-interface-test").toFile()
        context = TestContext(dir)
    }

    @After fun tearDown() {
        dir.deleteRecursively()
    }

    private fun repository() = SettingsRepository(context, LocaleStore(emptySharedPreferences(), null))

    private suspend fun restores(settings: SettingsRepository, values: Map<String, Any>) {
        val backup = JSONObject().put(Keys.ACCENT.name, "AMBER").put(Keys.LIVE_PREVIEW.name, true)
        values.forEach { (key, value) -> backup.put(key, value) }
        assertEquals(SettingsImportResult(), settings.importSettings(backup))
        assertEquals(AccentColor.AMBER, settings.accent.first())
        // The hidden preview panel of the old Live TV used to force the preview off here.
        assertTrue(settings.livePreviewEnabled.first())
        val exported = settings.exportSettings()
        assertEquals(emptyList<String>(), removed.keys.filter { exported.has(it) })
    }

    @Test fun `an old backup restores, the removed settings are skipped`() = runTest {
        restores(repository(), removed)
    }

    @Test fun `removed settings of the wrong type do not stop the restore`() = runTest {
        restores(repository(), removed.mapValues { (_, value) -> if (value is String) 7 else "broken" })
    }

    @Test fun `no setting reads a removed key`() {
        val names = Keys::class.java.declaredFields
            .filter { Preferences.Key::class.java.isAssignableFrom(it.type) }
            .map { it.isAccessible = true; (it.get(Keys) as Preferences.Key<*>).name }
        assertEquals(emptySet<String>(), removed.keys intersect names.toSet())
    }

    @Test fun `the clock's hours are the user's choice, and travel in a backup`() = runTest {
        val settings = repository()
        assertEquals(null, settings.clock24.first())
        settings.setClock24(true)
        assertEquals("24", settings.exportSettings().getString(Keys.CLOCK_HOURS.name))
        settings.importSettings(JSONObject().put(Keys.CLOCK_HOURS.name, "12"))
        assertEquals(false, settings.clock24.first())
        settings.importSettings(JSONObject().put(Keys.CLOCK_HOURS.name, "other"))
        assertEquals(null, settings.clock24.first())
    }

    @Test fun `pins of the removed rows are dropped, the others stay in order`() = runTest {
        val settings = repository()
        settings.setQuickPinnedKeys(listOf("accent", "vod_layout", "live_layout", "tab_PANEL_WIDTH", "tab_GUIDE_WIDTH", "tab_WEATHER", "ui_zoom"))
        assertEquals(listOf("accent", "ui_zoom"), settings.quickPinnedKeys.first())
        settings.setQuickPinnedKeys(emptyList())
    }
}
