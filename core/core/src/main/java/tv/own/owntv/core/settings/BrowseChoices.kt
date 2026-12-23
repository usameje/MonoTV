package tv.own.owntv.core.settings

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import org.json.JSONObject
import tv.own.owntv.core.settings.SettingsRepository.SortMode

/**
 * The Movies and Series sort, kept per profile under `<name>_<profileId>`. A profile that never picked
 * a sort follows the value the whole device used to share. The rules are apart from the store so they
 * can be tested.
 */
internal object BrowseChoices {
    const val SORT_MOVIES = "sort_movies"
    const val SORT_SERIES = "sort_series"

    private val sorts = listOf(SORT_MOVIES, SORT_SERIES)
    private val activeProfile = longPreferencesKey("active_profile_id")

    private fun sortKey(name: String, profileId: Long) = stringPreferencesKey("${name}_$profileId")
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

    /** `{ "<profileId>": { "sort_movies": "ALPHA" } }`, own values only. */
    fun export(prefs: Preferences): JSONObject {
        val out = JSONObject()
        prefs.asMap().forEach { (key, value) ->
            val name = sorts.firstOrNull { key.name.startsWith("${it}_") } ?: return@forEach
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
        }
    }

    fun forget(prefs: MutablePreferences, profileId: Long) {
        sorts.forEach { prefs.remove(sortKey(it, profileId)) }
    }
}
