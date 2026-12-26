package tv.own.owntv.core.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.mutablePreferencesOf
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.metadata.TestContext
import tv.own.owntv.core.metadata.emptySharedPreferences
import tv.own.owntv.core.player.EnginePreference
import tv.own.owntv.core.settings.SettingsRepository.Keys

/**
 * Verifies the Step 2 VOD engine default flip to [EnginePreference.EXO_FIRST] and its one-time
 * migration for existing installs.
 */
class VodEngineMigrationTest {
    private lateinit var dir: File
    private lateinit var context: Context

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("vod-engine-migration-test").toFile()
        context = TestContext(dir)
        runBlocking { context.dataStore.edit { it.clear() } }
    }

    @After
    fun tearDown() {
        runBlocking { context.dataStore.edit { it.clear() } }
        dir.deleteRecursively()
    }

    private fun repository() = SettingsRepository(context, LocaleStore(emptySharedPreferences(), null))

    @Test
    fun `fresh install defaults to EXO_FIRST even before migrations run`() = runTest {
        val repo = repository()
        assertEquals(EnginePreference.EXO_FIRST, repo.vodEnginePreference.first())
    }

    @Test
    fun `legacy vod_prefer_exo false or true resolves to EXO_FIRST when vod_engine is absent`() = runTest {
        val repo = repository()
        context.dataStore.edit { it[Keys.VOD_PREFER_EXO] = false }
        assertEquals(EnginePreference.EXO_FIRST, repo.vodEnginePreference.first())

        repo.migrateVodEngineExoFirstV1()
        assertEquals(EnginePreference.EXO_FIRST, repo.vodEnginePreference.first())

        context.dataStore.edit {
            it.clear()
            it[Keys.VOD_PREFER_EXO] = true
        }
        assertEquals(EnginePreference.EXO_FIRST, repo.vodEnginePreference.first())
    }

    @Test
    fun `existing stored MPV_FIRST migrates once to EXO_FIRST while later manual toggle persists`() = runTest {
        val repo = repository()
        // Simulate a pre-Step-2 install: vod_engine stored as MPV_FIRST with no migration flag yet.
        context.dataStore.edit {
            it[Keys.VOD_ENGINE] = EnginePreference.MPV_FIRST.name
            it[Keys.VOD_PREFER_EXO] = false
        }
        // Immediately reads as EXO_FIRST even before startup migration finishes.
        assertEquals(EnginePreference.EXO_FIRST, repo.vodEnginePreference.first())

        // One-time migration rewrites stored MPV_FIRST to EXO_FIRST and marks migrated.
        repo.migrateVodEngineExoFirstV1()
        assertEquals(EnginePreference.EXO_FIRST, repo.vodEnginePreference.first())

        // Manual switch to MPV_FIRST after migration is honored across future migrations.
        repo.setVodEnginePreference(EnginePreference.MPV_FIRST)
        assertEquals(EnginePreference.MPV_FIRST, repo.vodEnginePreference.first())

        repo.migrateVodEngineExoFirstV1()
        repo.runOneTimeMigrations()
        assertEquals(EnginePreference.MPV_FIRST, repo.vodEnginePreference.first())
    }

    @Test
    fun `backup restore of explicit VOD_ENGINE marks migration complete when device settings are imported`() = runTest {
        val repo = repository()
        repo.importSettings(JSONObject().put(Keys.VOD_ENGINE.name, EnginePreference.MPV_FIRST.name))
        assertEquals(EnginePreference.MPV_FIRST, repo.vodEnginePreference.first())

        repo.migrateVodEngineExoFirstV1()
        assertEquals(EnginePreference.MPV_FIRST, repo.vodEnginePreference.first())
    }

    @Test
    fun `pre-Step-2 stored MPV_FIRST with no migration flag resolves to and migrates once to EXO_FIRST`() {
        val prefs = mutablePreferencesOf(
            Keys.VOD_ENGINE to EnginePreference.MPV_FIRST.name,
            Keys.VOD_PREFER_EXO to false,
        )
        assertEquals(EnginePreference.EXO_FIRST, resolveVodEngine(prefs))

        applyVodEngineExoFirstV1(prefs)
        assertEquals(EnginePreference.EXO_FIRST.name, prefs[Keys.VOD_ENGINE])
        assertEquals(true, prefs[Keys.VOD_ENGINE_EXO_FIRST_V1])
        assertEquals(EnginePreference.EXO_FIRST, resolveVodEngine(prefs))

        prefs[Keys.VOD_ENGINE] = EnginePreference.MPV_FIRST.name
        applyVodEngineExoFirstV1(prefs)
        assertEquals(EnginePreference.MPV_FIRST, resolveVodEngine(prefs))
    }

    @Test
    fun `manual save before migration runs marks migration complete and preserves user choice`() = runTest {
        val repo = repository()
        repo.setVodEnginePreference(EnginePreference.MPV_ONLY)
        assertEquals(EnginePreference.MPV_ONLY, repo.vodEnginePreference.first())

        repo.migrateVodEngineExoFirstV1()
        assertEquals(EnginePreference.MPV_ONLY, repo.vodEnginePreference.first())
    }
}
