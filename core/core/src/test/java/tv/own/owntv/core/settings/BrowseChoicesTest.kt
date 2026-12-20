package tv.own.owntv.core.settings

import androidx.datastore.preferences.core.MutablePreferences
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
    private val rating = BrowseChoices.RATING_MOVIES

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
    fun `the rating filter is per profile and All removes it`() {
        val prefs = mutablePreferencesOf().use(1)
        BrowseChoices.writeRating(prefs, rating, 70)
        assertNull(BrowseChoices.rating(prefs.use(2), rating))
        assertEquals(70, BrowseChoices.rating(prefs.use(1), rating))
        BrowseChoices.writeRating(prefs, rating, null)
        assertNull(BrowseChoices.rating(prefs, rating))
    }

    @Test
    fun `backup restores onto the mapped profiles only`() {
        val source = mutablePreferencesOf().use(1)
        BrowseChoices.writeSort(source, movies, SortMode.DATE_ADDED)
        BrowseChoices.writeRating(source, rating, 75)
        val exported = BrowseChoices.export(source)
        val remapped = JSONObject().put("9", exported.getJSONObject("1")).put("8", exported.getJSONObject("1"))

        val target = mutablePreferencesOf()
        BrowseChoices.import(target, remapped, setOf(9L))

        assertEquals(SortMode.DATE_ADDED, BrowseChoices.sort(target.use(9), movies))
        assertEquals(75, BrowseChoices.rating(target, rating))
        assertNull(BrowseChoices.rating(target.use(8), rating))
    }

    @Test
    fun `unknown values are dropped and a deleted profile is forgotten`() {
        val prefs = mutablePreferencesOf().use(1)
        BrowseChoices.import(prefs, JSONObject().put("1", JSONObject().put(movies, "YEAR").put(rating, 500)), setOf(1L))
        assertEquals(SortMode.PLAYLIST, BrowseChoices.sort(prefs, movies))
        assertNull(BrowseChoices.rating(prefs, rating))

        BrowseChoices.writeSort(prefs, movies, SortMode.ALPHA)
        BrowseChoices.writeRating(prefs, rating, 60)
        BrowseChoices.forget(prefs, 1)
        assertEquals(SortMode.PLAYLIST, BrowseChoices.sort(prefs, movies))
        assertNull(BrowseChoices.rating(prefs, rating))
    }
}
