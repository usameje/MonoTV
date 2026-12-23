package tv.own.owntv.core.settings

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.settings.SettingsRepository.SortMode

class BrowseChoicesTest {
    private val movies = BrowseChoices.SORT_MOVIES

    private fun MutablePreferences.use(profileId: Long) = apply {
        this[longPreferencesKey("active_profile_id")] = profileId
    }

    @Test
    fun `a profile without its own sort follows the shared one`() {
        val prefs = mutablePreferencesOf(stringPreferencesKey(movies) to "ALPHA").use(1)
        assertEquals(SortMode.ALPHA, BrowseChoices.sort(prefs, movies))
        BrowseChoices.writeSort(prefs, movies, SortMode.RATING)
        assertEquals(SortMode.RATING, BrowseChoices.sort(prefs, movies))
        assertEquals(SortMode.ALPHA, BrowseChoices.sort(prefs.use(2), movies))
    }

    @Test
    fun `backup restores onto the mapped profiles only`() {
        val source = mutablePreferencesOf().use(1)
        BrowseChoices.writeSort(source, movies, SortMode.DATE_ADDED)
        val exported = BrowseChoices.export(source)
        val remapped = JSONObject().put("9", exported.getJSONObject("1")).put("8", exported.getJSONObject("1"))

        val target = mutablePreferencesOf()
        BrowseChoices.import(target, remapped, setOf(9L))

        assertEquals(SortMode.DATE_ADDED, BrowseChoices.sort(target.use(9), movies))
        assertEquals(SortMode.PLAYLIST, BrowseChoices.sort(target.use(8), movies))
    }

    @Test
    fun `unknown values are dropped and a deleted profile is forgotten`() {
        val prefs = mutablePreferencesOf().use(1)
        BrowseChoices.import(prefs, JSONObject().put("1", JSONObject().put(movies, "YEAR").put("rating_movies", 70)), setOf(1L))
        assertEquals(SortMode.PLAYLIST, BrowseChoices.sort(prefs, movies))
        // The rating filter of older versions is gone: its value is skipped like any unknown one.
        assertNull(prefs[intPreferencesKey("rating_movies_1")])

        BrowseChoices.writeSort(prefs, movies, SortMode.ALPHA)
        BrowseChoices.forget(prefs, 1)
        assertEquals(SortMode.PLAYLIST, BrowseChoices.sort(prefs, movies))
    }
}
