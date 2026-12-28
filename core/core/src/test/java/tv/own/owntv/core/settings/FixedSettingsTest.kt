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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import tv.own.owntv.core.model.HomeConfig
import tv.own.owntv.core.model.HomeRow
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.player.EnginePreference
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.metadata.TestContext
import tv.own.owntv.core.metadata.emptySharedPreferences
import tv.own.owntv.core.settings.SettingsRepository.Keys
import tv.own.owntv.core.skip.SkipKind
import tv.own.owntv.core.skip.SkipMode
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.UiFontScale

/**
 * The TV has no row for these settings any more. What a backup, a sync or an older version stored for
 * them must not reach the TV, must reach the phone, and must stay in the next backup.
 */
class FixedSettingsTest {
    private lateinit var dir: File
    private lateinit var context: Context
    private val profile = 7_800L

    @Before fun setUp() {
        dir = Files.createTempDirectory("fixed-settings-test").toFile()
        context = TestContext(dir)
    }

    @After fun tearDown() {
        dir.deleteRecursively()
    }

    private fun repository(fixed: FixedSettings) =
        SettingsRepository(context, LocaleStore(emptySharedPreferences(), null), fixed = fixed)

    private val backup = JSONObject()
        .put(Keys.ACCENT.name, "AMBER")
        .put(Keys.SEEK_STEP_SEC.name, 60)
        .put(Keys.DEFAULT_VOLUME.name, 40)
        .put(Keys.GUIDE_DAYS_TO_KEEP.name, 2)
        .put(Keys.METADATA_MODE.name, MetadataMode.PROVIDER.name)
        .put(Keys.LIVE_LATENCY_MODE.name, LiveLatency.entries.first { it != LiveLatency.DEFAULT }.name)
        .put(Keys.NAV_MENU_MODE.name, SettingsRepository.NavMenuMode.DYNAMIC.name)
        .put(Keys.AUTO_PLAY_NEXT.name, false)
        .put(Keys.NAV_MENU_HIDDEN.name, org.json.JSONArray(listOf("SPORTS")))

    @Test fun `a restored value of a removed row is not read on TV, is read on the phone, and is backed up again`() = runTest {
        val tv = repository(FixedSettings.TV)
        val phone = repository(FixedSettings.NONE)
        tv.importSettings(backup)

        assertEquals(AccentColor.TEAL, tv.accent.first())
        assertEquals(SeekSteps.DEFAULT_SEEK_STEP_SEC, tv.seekStepSec.first())
        assertEquals(100, tv.defaultVolume.first())
        assertEquals(7, tv.guideDaysToKeep.first())
        assertEquals(MetadataMode.TMDB_ONLY, tv.metadataMode.first())
        assertEquals(LiveLatency.DEFAULT.name, tv.liveLatencyMode.first())
        assertEquals(SettingsRepository.NavMenuMode.STATIC, tv.navMenuMode.first())
        // A row the TV still has keeps its restored value.
        assertFalse(tv.autoPlayNext.first())
        assertEquals(setOf("SPORTS"), tv.navMenuHidden.first())

        assertEquals(AccentColor.AMBER, phone.accent.first())
        assertEquals(60, phone.seekStepSec.first())
        assertEquals(2, phone.guideDaysToKeep.first())

        val again = tv.exportSettings()
        assertEquals("AMBER", again.getString(Keys.ACCENT.name))
        assertEquals(60, again.getInt(Keys.SEEK_STEP_SEC.name))
    }

    @Test fun `restored engine and decoder choices do not reach the TV, nor does a playlist's own engine`() = runTest {
        val tv = repository(FixedSettings.TV)
        val phone = repository(FixedSettings.NONE)
        val source = SourceEntity(
            name = "P", type = SourceType.M3U, url = "",
            liveEnginePreference = EnginePreference.MPV_ONLY.name, vodEnginePreference = EnginePreference.MPV_FIRST.name,
        )
        // Written the way the older TV app did it, then restored over it from a backup.
        phone.setLiveEnginePreference(EnginePreference.MPV_ONLY)
        phone.setVodEnginePreference(EnginePreference.MPV_ONLY)
        phone.setHwDecoding(false)
        phone.setSoftwareDecodeAbove1080p(true)
        phone.setTunneledPlayback(true)
        phone.setAudioPassthrough(false)
        val backup = phone.exportSettings()
        tv.importSettings(backup)

        assertEquals(EnginePreference.EXO_FIRST, tv.liveEnginePreference.first())
        assertEquals(EnginePreference.EXO_FIRST, tv.vodEnginePreference.first())
        assertTrue(tv.hwDecoding.first())
        assertFalse(tv.softwareDecodeAbove1080p.first())
        assertFalse(tv.tunneledPlayback.first())
        assertTrue(tv.audioPassthrough.first())
        assertNull(tv.liveEngineOf(source))
        assertNull(tv.vodEngineOf(source))

        assertEquals(EnginePreference.MPV_ONLY, phone.liveEnginePreference.first())
        assertEquals(EnginePreference.MPV_ONLY, phone.vodEnginePreference.first())
        assertFalse(phone.hwDecoding.first())
        assertEquals(EnginePreference.MPV_ONLY, phone.liveEngineOf(source))
        assertEquals(EnginePreference.MPV_FIRST, phone.vodEngineOf(source))
        assertEquals(EnginePreference.MPV_ONLY.name, tv.exportSettings().getString(Keys.LIVE_ENGINE.name))
    }

    @Test fun `a profile's own size, Home rows and menu order are not read on TV either`() = runTest {
        val tv = repository(FixedSettings.TV)
        val before = tv.activeProfileId.first()
        tv.setActiveProfile(profile)
        try {
            tv.importProfileDisplay(JSONObject().put("$profile", JSONObject().put("f", UiFontScale.MAX)), setOf(profile))
            tv.updateHomeConfig(profile) { it.copy(hidden = setOf(HomeRow.TRENDING)) }
            assertEquals(UiFontScale.DEFAULT, tv.fontCustomization.first().sizePercent)
            assertEquals(HomeConfig(), tv.homeConfig(profile).first())
            assertTrue(HomeRow.TRENDING in repository(FixedSettings.NONE).homeConfig(profile).first().hidden)
        } finally {
            tv.updateHomeConfig(profile) { HomeConfig() }
            tv.forgetProfileDisplay(profile)
            tv.setActiveProfile(before)
        }
    }

    @Test fun `rows that became one follow the one that is left`() = runTest {
        val tv = repository(FixedSettings.TV)
        tv.setSkipMode(SkipKind.INTRO, SkipMode.OFF)
        tv.setSkipMode(SkipKind.CREDITS, SkipMode.entries.first { it != SkipMode.OFF })
        val read = tv.skipChoices.first()
        assertEquals(listOf(SkipMode.OFF, SkipMode.OFF, SkipMode.OFF, SkipMode.OFF), listOf(read.intro, read.recap, read.credits, read.preview))
    }
}
