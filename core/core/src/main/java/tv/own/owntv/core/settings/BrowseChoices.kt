package tv.own.owntv.core.settings

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import org.json.JSONObject
import tv.own.owntv.core.settings.SettingsRepository.SortMode

/**
 * The Movies and Series sort and rating filter, kept per profile under `<name>_<profileId>`. A profile
 * that never picked a sort follows the value the whole device used to share. A rating filter is the
 * minimum rating x10; no stored value means "All". The rules are apart from the store so they can be tested.
 */
internal object BrowseChoices {
    const val SORT_MOVIES = "sort_movies"
    const val SORT_SERIES = "sort_series"
    const val RATING_MOVIES = "rating_movies"
    const val RATING_SERIES = "rating_series"

    private val sorts = listOf(SORT_MOVIES, SORT_SERIES)
    private val ratings = listOf(RATING_MOVIES, RATING_SERIES)
    private val activeProfile = longPreferencesKey("active_profile_id")

    private fun sortKey(name: String, profileId: Long) = stringPreferencesKey("${name}_$profileId")
    private fun ratingKey(name: String, profileId: Long) = intPreferencesKey("${name}_$profileId")
    private fun activeId(prefs: Preferences): Long? = prefs[activeProfile]?.takeIf { it >= 0 }
    private fun parseSort(raw: String?): SortMode? = SortMode.entries.firstOrNull { it.name == raw }

    fun sort(prefs: Preferences, name: String): SortMode {
        val own = activeId(prefs)?.let { parseSort(prefs[sortKey(name, it)]) }
        return own ?: parseSort(prefs[stringPreferencesKey(name)]) ?: SortMode.PLAYLIST
    }

    fun writeSort(prefs: MutablePreferences, name: String, mode: SortMode) {
        val profileId = activeId(prefs)
        prefs[profileId?.let { sortKey(name, it) } ?: stringPreferencesKey(name)] = mode.name
    }

    fun rating(prefs: Preferences, name: String): Int? = activeId(prefs)?.let { prefs[ratingKey(name, it)] }

    fun writeRating(prefs: MutablePreferences, name: String, minimumX10: Int?) {
        val profileId = activeId(prefs) ?: return
        if (minimumX10 == null) prefs.remove(ratingKey(name, profileId))
        else prefs[ratingKey(name, profileId)] = minimumX10
    }

    /** `{ "<profileId>": { "sort_movies": "ALPHA", "rating_movies": 70 } }`, own values only. */
    fun export(prefs: Preferences): JSONObject {
        val out = JSONObject()
        prefs.asMap().forEach { (key, value) ->
            val name = (sorts + ratings).firstOrNull { key.name.startsWith("${it}_") } ?: return@forEach
            val profileId = key.name.removePrefix("${name}_").toLongOrNull()?.toString() ?: return@forEach
            (out.optJSONObject(profileId) ?: JSONObject().also { out.put(profileId, it) }).put(name, value)
        }
        return out
    }

    /** Restores [export]'s values for profiles in [existingProfileIds]; unknown values are dropped. */
    fun import(prefs: MutablePreferences, o: JSONObject, existingProfileIds: Set<Long>) {
        o.keys().forEach { key ->
            val profileId = key.toLongOrNull()?.takeIf { it in existingProfileIds } ?: return@forEach
            val values = o.optJSONObject(key) ?: return@forEach
            sorts.forEach { name ->
                parseSort(values.optString(name))?.let { prefs[sortKey(name, profileId)] = it.name }
            }
            ratings.forEach { name ->
                values.optInt(name).takeIf { it in 1..100 }?.let { prefs[ratingKey(name, profileId)] = it }
            }
        }
    }

    fun forget(prefs: MutablePreferences, profileId: Long) {
        sorts.forEach { prefs.remove(sortKey(it, profileId)) }
        ratings.forEach { prefs.remove(ratingKey(it, profileId)) }
    }
}
