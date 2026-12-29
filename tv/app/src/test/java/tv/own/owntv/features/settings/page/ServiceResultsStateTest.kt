package tv.own.owntv.features.settings.page

import android.app.Application
import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import androidx.compose.runtime.remember

/** The result page in the Settings page state: its own back row, and the page under a repair. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ServiceResultsStateTest {
    @Test
    fun `Back on the result page returns to the services row`() {
        val state = SettingsPageState(place = SettingsPlace.FIX)
        state.open(SettingsSub.SERVICES, "services")
        state.close()
        assertEquals(SettingsPlace.FIX, state.place)
        assertNull(state.sub)
        assertNull(state.under)
        assertEquals("services", state.row)
        assertTrue(state.wantsRows)
    }

    @Test
    fun `a repair opened from the result page comes back to its row`() {
        val state = SettingsPageState(place = SettingsPlace.FIX)
        state.open(SettingsSub.SERVICES, "services")
        state.open(SettingsSub.TMDB, "service_film_info_0")
        assertEquals(SettingsSub.TMDB, state.sub)
        assertEquals(SettingsSub.SERVICES, state.under)
        assertEquals("service_film_info_0", state.row)
        state.close()
        assertEquals(SettingsSub.SERVICES, state.sub)
        assertNull(state.under)
        assertEquals("service_film_info_0", state.row)
        assertTrue(state.wantsRows)
    }

    @Test
    fun `a repair opened from Fix problems does not remember the result page`() {
        val state = SettingsPageState(place = SettingsPlace.FIX)
        state.open(SettingsSub.TMDB, "tmdb_key")
        assertNull(state.under)
        state.close()
        assertNull(state.sub)
        assertEquals("tmdb_key", state.row)
    }

    @Test
    fun `another place and a link forget the result page under a repair`() {
        val state = SettingsPageState(place = SettingsPlace.FIX)
        state.open(SettingsSub.SERVICES, "services")
        state.open(SettingsSub.TMDB, "service_film_info_0")
        state.show(SettingsPlace.APP)
        assertNull(state.under)
        assertNull(state.sub)
        state.open(SettingsSub.SERVICES, "services")
        state.open(SettingsSub.TMDB, "service_film_info_0")
        state.jump(SettingsPlace.FIX, SettingsSub.PLAYLISTS, "playlists")
        assertNull(state.under)
        assertEquals(SettingsSub.PLAYLISTS, state.sub)
        assertEquals("playlists", state.row)
    }

    @Test
    fun `the result page under a repair is saved and restored`() {
        val state = SettingsPageState(place = SettingsPlace.FIX)
        state.open(SettingsSub.SERVICES, "services")
        state.open(SettingsSub.TMDB, "service_film_info_0")
        val scope = object : SaverScope { override fun canBeSaved(value: Any): Boolean = true }
        val saved = with(SettingsPageState.Saver) { with(scope) { save(state) } }
        val restored = saved?.let { SettingsPageState.Saver.restore(it) }
        assertEquals(SettingsPlace.FIX, restored?.place)
        assertEquals(SettingsSub.TMDB, restored?.sub)
        assertEquals(SettingsSub.SERVICES, restored?.under)
        assertEquals("service_film_info_0", restored?.row)
    }
}
