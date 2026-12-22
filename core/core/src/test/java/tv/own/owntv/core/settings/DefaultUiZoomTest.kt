package tv.own.owntv.core.settings

import android.content.Context
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.metadata.TestContext
import tv.own.owntv.core.metadata.emptySharedPreferences

/** Each app's own zoom default: the TV names 100, mobile names none and keeps 90. */
class DefaultUiZoomTest {
    private lateinit var dir: File
    private lateinit var context: Context
    private val profile = 7_700L

    @Before fun setUp() {
        dir = Files.createTempDirectory("default-zoom-test").toFile()
        context = TestContext(dir)
    }

    @After fun tearDown() {
        dir.deleteRecursively()
    }

    private val locale get() = LocaleStore(emptySharedPreferences(), null)

    @Test fun `nothing saved gives the default, a saved zoom stays, reset gives the default`() = runTest {
        val tv = SettingsRepository(context, locale, defaultUiZoom = 100)
        val mobile = SettingsRepository(context, locale)
        val before = tv.activeProfileId.first()
        tv.setActiveProfile(profile)
        try {
            assertEquals(100, tv.uiZoomPercent.first())
            assertEquals(90, mobile.uiZoomPercent.first())
            for (saved in listOf(90, 110)) {
                // As an older version or a backup left it.
                tv.importProfileDisplay(JSONObject().put("$profile", JSONObject().put("z", saved)), setOf(profile))
                assertEquals(saved, tv.uiZoomPercent.first())
                assertEquals(saved, mobile.uiZoomPercent.first())
            }
            tv.setUiZoomPercent(tv.defaultUiZoom)
            assertEquals(100, tv.uiZoomPercent.first())
        } finally {
            tv.forgetProfileDisplay(profile)
            tv.setActiveProfile(before)
        }
    }
}
